package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.FechamentoDiario;
import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.LancamentoNaoEncontradoException;
import br.com.fluxocaixa.lancamentos.domain.RegraDeNegocioException;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.FechamentoDiarioRepository;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.LancamentoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Fronteira transacional da escrita.
 *
 * Lancamento e evento de outbox sao gravados na MESMA transacao — e so por isso
 * nao existe janela em que o lancamento esteja no banco sem o evento correspondente.
 */
@Service
public class EscritaLancamentoService {

    private static final Logger log = LoggerFactory.getLogger(EscritaLancamentoService.class);

    private final LancamentoRepository lancamentos;
    private final FechamentoDiarioRepository fechamentos;
    private final PublicadorDeEventos publicador;

    public EscritaLancamentoService(LancamentoRepository lancamentos,
                                    FechamentoDiarioRepository fechamentos,
                                    PublicadorDeEventos publicador) {
        this.lancamentos = lancamentos;
        this.fechamentos = fechamentos;
        this.publicador = publicador;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Lancamento gravar(Lancamento lancamento, String tipoEvento) {
        garantirDiaAberto(lancamento.getMerchantId(), lancamento.getDataCompetencia());
        var salvo = lancamentos.saveAndFlush(lancamento);
        publicador.enfileirar(salvo, tipoEvento);
        log.info("lancamento registrado id={} merchant={} tipo={} valor={} data={}",
                salvo.getId(), salvo.getMerchantId(), salvo.getTipo(), salvo.getValor(), salvo.getDataCompetencia());
        return salvo;
    }

    @Transactional
    public void fecharDia(UUID merchantId, LocalDate data, String solicitante) {
        if (fechamentos.existsByMerchantIdAndDataCompetencia(merchantId, data)) {
            return;
        }
        fechamentos.save(new FechamentoDiario(merchantId, data, solicitante));
        log.info("dia fechado merchant={} data={} por={}", merchantId, data, solicitante);
    }

    @Transactional(readOnly = true)
    public Lancamento carregar(UUID merchantId, UUID id) {
        return lancamentos.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new LancamentoNaoEncontradoException(id));
    }

    private void garantirDiaAberto(UUID merchantId, LocalDate data) {
        if (fechamentos.existsByMerchantIdAndDataCompetencia(merchantId, data)) {
            throw new RegraDeNegocioException(
                    "O dia " + data + " ja foi fechado. Registre um lancamento de ajuste na data corrente.");
        }
    }
}
