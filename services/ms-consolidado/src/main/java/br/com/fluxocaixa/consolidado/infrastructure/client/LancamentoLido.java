package br.com.fluxocaixa.consolidado.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record LancamentoLido(
        UUID id,
        UUID merchantId,
        String tipo,
        BigDecimal valor,
        String moeda,
        LocalDate dataCompetencia,
        Instant criadoEm
) {
}
