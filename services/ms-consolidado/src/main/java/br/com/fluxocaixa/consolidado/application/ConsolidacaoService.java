package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.TipoLancamento;
import br.com.fluxocaixa.consolidado.infrastructure.persistence.EventoProcessadoRepository;
import br.com.fluxocaixa.consolidado.infrastructure.persistence.SaldoDiarioRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class ConsolidacaoService {

    private static final Logger log = LoggerFactory.getLogger(ConsolidacaoService.class);

    private final SaldoDiarioRepository saldos;
    private final EventoProcessadoRepository processados;
    private final Counter aplicados;
    private final Counter ignorados;
    private final Counter invalidos;
    private final Timer latenciaFimAFim;

    public ConsolidacaoService(SaldoDiarioRepository saldos,
                               EventoProcessadoRepository processados,
                               MeterRegistry metricas) {
        this.saldos = saldos;
        this.processados = processados;
        this.aplicados = Counter.builder("consolidado.eventos.aplicados").register(metricas);
        this.ignorados = Counter.builder("consolidado.eventos.duplicados").register(metricas);
        this.invalidos = Counter.builder("consolidado.eventos.invalidos").register(metricas);
        this.latenciaFimAFim = Timer.builder("consolidado.lag.evento")
                .description("Tempo entre o registro do lancamento e sua aplicacao no consolidado")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(metricas);
    }

    /**
     * Aplica o evento ao read model. Deduplicacao e agregacao acontecem na mesma
     * transacao: ou o evento e marcado como processado E somado, ou nada acontece
     * e a mensagem volta para reentrega.
     */
    @Transactional
    @CacheEvict(value = "saldo-diario",
            key = "#evento.merchantId().toString() + ':' + #evento.dataCompetencia().toString()")
    public Resultado aplicar(EventoLancamentoV1 evento) {
        if (!evento.valido()) {
            invalidos.increment();
            log.warn("evento descartado por payload incompleto: eventId={}", evento.eventId());
            return Resultado.INVALIDO;
        }

        var novo = processados.registrarSeNovo(evento.eventId(), evento.lancamentoId(), Instant.now());
        if (novo == 0) {
            ignorados.increment();
            log.debug("evento ja processado, ignorado: eventId={}", evento.eventId());
            return Resultado.DUPLICADO;
        }

        var tipo = TipoLancamento.valueOf(evento.tipo());
        var valor = evento.valor();
        var credito = tipo == TipoLancamento.CREDITO ? valor : BigDecimal.ZERO;
        var debito = tipo == TipoLancamento.DEBITO ? valor : BigDecimal.ZERO;
        var delta = tipo == TipoLancamento.CREDITO ? valor : valor.negate();

        saldos.aplicar(evento.merchantId(), evento.dataCompetencia(), credito, debito, delta,
                evento.moedaOuPadrao(), evento.occurredAt() == null ? Instant.now() : evento.occurredAt());

        aplicados.increment();
        if (evento.occurredAt() != null) {
            latenciaFimAFim.record(java.time.Duration.between(evento.occurredAt(), Instant.now()));
        }
        return Resultado.APLICADO;
    }

    public enum Resultado {
        APLICADO, DUPLICADO, INVALIDO
    }
}
