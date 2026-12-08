package br.com.fluxocaixa.consolidado.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Deduplicacao do consumidor.
 *
 * A entrega do Kafka e at-least-once: rebalance, retry ou replay reentregam a mesma
 * mensagem. Sem este registro, cada reentrega somaria o valor de novo e o saldo ficaria
 * inflado — o tipo de erro que so aparece em producao, sob falha.
 */
@Entity
@Table(name = "evento_processado")
public class EventoProcessado {

    @Id
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "lancamento_id", nullable = false)
    private UUID lancamentoId;

    @Column(name = "processado_em", nullable = false)
    private Instant processadoEm;

    protected EventoProcessado() {
    }

    public EventoProcessado(UUID eventId, UUID lancamentoId) {
        this.eventId = eventId;
        this.lancamentoId = lancamentoId;
        this.processadoEm = Instant.now();
    }

    public UUID getEventId() { return eventId; }
    public UUID getLancamentoId() { return lancamentoId; }
    public Instant getProcessadoEm() { return processadoEm; }
}
