package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.infrastructure.client.LancamentoLido;
import br.com.fluxocaixa.consolidado.infrastructure.persistence.SaldoDiarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Fronteira transacional do rebuild. Separada do orquestrador porque uma chamada
 * interna (this.metodo) nao passa pelo proxy do Spring e perderia a transacao.
 */
@Service
public class EscritaConsolidadoService {

    private final SaldoDiarioRepository saldos;

    public EscritaConsolidadoService(SaldoDiarioRepository saldos) {
        this.saldos = saldos;
    }

    @Transactional
    public int limparPeriodo(UUID merchantId, LocalDate inicio, LocalDate fim) {
        return saldos.limparPeriodo(merchantId, inicio, fim);
    }

    /** Uma pagina do backfill por transacao: lote grande o bastante para ser rapido, pequeno para nao travar. */
    @Transactional
    public void aplicarLote(List<LancamentoLido> lancamentos) {
        for (LancamentoLido l : lancamentos) {
            var credito = "CREDITO".equals(l.tipo()) ? l.valor() : BigDecimal.ZERO;
            var debito = "DEBITO".equals(l.tipo()) ? l.valor() : BigDecimal.ZERO;
            var delta = "CREDITO".equals(l.tipo()) ? l.valor() : l.valor().negate();
            saldos.aplicar(l.merchantId(), l.dataCompetencia(), credito, debito, delta,
                    l.moeda() == null ? "BRL" : l.moeda(),
                    l.criadoEm() == null ? Instant.now() : l.criadoEm());
        }
    }
}
