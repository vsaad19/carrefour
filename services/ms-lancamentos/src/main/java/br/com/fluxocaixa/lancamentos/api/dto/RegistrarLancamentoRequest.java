package br.com.fluxocaixa.lancamentos.api.dto;

import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RegistrarLancamentoRequest(

        @NotNull
        @Schema(description = "CREDITO (entrada) ou DEBITO (saida)", example = "CREDITO")
        TipoLancamento tipo,

        @NotNull
        @DecimalMin(value = "0.0001", message = "valor deve ser maior que zero")
        @Digits(integer = 15, fraction = 4)
        @Schema(description = "Valor absoluto, sempre positivo", example = "1250.75")
        BigDecimal valor,

        @Pattern(regexp = "^[A-Za-z]{3}$", message = "moeda deve seguir ISO-4217")
        @Schema(description = "Moeda ISO-4217", example = "BRL", defaultValue = "BRL")
        String moeda,

        @NotNull
        @Schema(description = "Dia a que o lancamento pertence no fluxo de caixa", example = "2026-12-07")
        LocalDate dataCompetencia,

        @Size(max = 255)
        String descricao,

        @Size(max = 60)
        @Schema(example = "VENDA_CARTAO")
        String categoria
) {
    public String moedaOuPadrao() {
        return moeda == null || moeda.isBlank() ? "BRL" : moeda;
    }
}
