package br.com.fluxocaixa.consolidado.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

public record ReprocessarRequest(
        @Schema(description = "Nulo reconstroi o periodo de todos os comerciantes") UUID merchantId,
        @NotNull LocalDate inicio,
        @NotNull LocalDate fim
) {
}
