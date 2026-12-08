package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.LancamentoNaoEncontradoException;
import br.com.fluxocaixa.lancamentos.domain.RegraDeNegocioException;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.LancamentoRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Orquestracao do caso de uso. Fica deliberadamente FORA da transacao de escrita:
 * quando duas requisicoes concorrentes carregam a mesma Idempotency-Key, a transacao
 * perdedora morre com violacao de constraint e esta camada ainda consegue reler o
 * vencedor numa transacao nova — o que seria impossivel dentro da transacao abortada.
 */
@Service
public class LancamentoService {

    private final LancamentoRepository lancamentos;
    private final EscritaLancamentoService escrita;
    private final Counter registrados;
    private final Counter duplicados;

    public LancamentoService(LancamentoRepository lancamentos,
                             EscritaLancamentoService escrita,
                             MeterRegistry metricas) {
        this.lancamentos = lancamentos;
        this.escrita = escrita;
        this.registrados = Counter.builder("lancamentos.registrados")
                .description("Lancamentos aceitos e persistidos").register(metricas);
        this.duplicados = Counter.builder("lancamentos.duplicados")
                .description("Requisicoes resolvidas pela chave de idempotencia").register(metricas);
    }

    public ResultadoRegistro registrar(RegistrarLancamentoCommand comando) {
        var existente = buscarPorChave(comando.merchantId(), comando.idempotencyKey());
        if (existente != null) {
            duplicados.increment();
            return new ResultadoRegistro(existente, false);
        }

        var lancamento = Lancamento.novo(
                comando.merchantId(), comando.tipo(), comando.valor(), comando.moeda(),
                comando.dataCompetencia(), comando.descricao(), comando.categoria(),
                comando.idempotencyKey(), comando.solicitante());

        return gravarTolerandoCorrida(lancamento, "LancamentoRegistrado",
                comando.merchantId(), comando.idempotencyKey());
    }

    public ResultadoRegistro estornar(EstornarLancamentoCommand comando) {
        var original = escrita.carregar(comando.merchantId(), comando.lancamentoId());
        var chaveEstorno = Lancamento.chaveDeEstorno(original.getId());

        var jaEstornado = buscarPorChave(comando.merchantId(), chaveEstorno);
        if (jaEstornado != null) {
            duplicados.increment();
            return new ResultadoRegistro(jaEstornado, false);
        }

        var estorno = original.estornar(comando.solicitante());
        return gravarTolerandoCorrida(estorno, "LancamentoEstornado", comando.merchantId(), chaveEstorno);
    }

    private ResultadoRegistro gravarTolerandoCorrida(Lancamento lancamento, String tipoEvento,
                                                     UUID merchantId, String idempotencyKey) {
        try {
            var salvo = escrita.gravar(lancamento, tipoEvento);
            registrados.increment();
            return new ResultadoRegistro(salvo, true);
        } catch (DataIntegrityViolationException corrida) {
            duplicados.increment();
            var vencedor = buscarPorChave(merchantId, idempotencyKey);
            if (vencedor == null) {
                throw corrida;
            }
            return new ResultadoRegistro(vencedor, false);
        }
    }

    @Transactional(readOnly = true)
    public Lancamento buscarPorChave(UUID merchantId, String idempotencyKey) {
        return lancamentos.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey).orElse(null);
    }

    @Transactional(readOnly = true)
    public Page<Lancamento> consultar(UUID merchantId, LocalDate inicio, LocalDate fim, Pageable pageable) {
        if (inicio.isAfter(fim)) {
            throw new RegraDeNegocioException("dataInicio nao pode ser posterior a dataFim");
        }
        return lancamentos.buscarPorPeriodo(merchantId, inicio, fim, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Lancamento> consultarParaReprocessamento(UUID merchantId, LocalDate inicio, LocalDate fim,
                                                         Pageable pageable) {
        if (inicio.isAfter(fim)) {
            throw new RegraDeNegocioException("inicio nao pode ser posterior a fim");
        }
        return lancamentos.buscarParaReprocessamento(merchantId, inicio, fim, pageable);
    }

    @Transactional(readOnly = true)
    public Lancamento buscar(UUID merchantId, UUID id) {
        return lancamentos.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new LancamentoNaoEncontradoException(id));
    }

    public void fecharDia(UUID merchantId, LocalDate data, String solicitante) {
        escrita.fecharDia(merchantId, data, solicitante);
    }

    public record ResultadoRegistro(Lancamento lancamento, boolean criado) {
    }
}
