package br.com.fluxocaixa.consolidado.application;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Contrato de entrada (docs/contracts/lancamento-evento-v1.schema.json).
 *
 * Copia deliberada do record do ms-lancamentos: os dois bounded contexts compartilham
 * o SCHEMA, nao uma biblioteca. @JsonIgnoreProperties mantem o consumidor tolerante a
 * campos novos — produtor pode evoluir o evento sem quebrar este servico.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventoLancamentoV1(
        UUID eventId,
        String eventType,
        Integer schemaVersion,
        Instant occurredAt,
        UUID merchantId,
        UUID lancamentoId,
        String tipo,
        BigDecimal valor,
        String moeda,
        LocalDate dataCompetencia,
        String categoria,
        UUID estornoDe
) {

    public boolean valido() {
        return eventId != null && merchantId != null && lancamentoId != null
                && tipo != null && valor != null && dataCompetencia != null
                && schemaVersion != null && schemaVersion == 1;
    }

    public String moedaOuPadrao() {
        return moeda == null || moeda.isBlank() ? "BRL" : moeda;
    }
}
