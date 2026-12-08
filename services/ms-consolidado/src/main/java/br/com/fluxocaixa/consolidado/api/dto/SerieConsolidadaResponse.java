package br.com.fluxocaixa.consolidado.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SerieConsolidadaResponse(
        UUID merchantId,
        LocalDate inicio,
        LocalDate fim,
        BigDecimal saldoAcumulado,
        List<SaldoDiarioResponse> dias
) {
}
