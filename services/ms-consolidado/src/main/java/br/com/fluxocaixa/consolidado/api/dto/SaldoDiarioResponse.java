package br.com.fluxocaixa.consolidado.api.dto;

import br.com.fluxocaixa.consolidado.application.SaldoDiarioView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SaldoDiarioResponse(
        UUID merchantId,
        LocalDate data,
        BigDecimal totalCreditos,
        BigDecimal totalDebitos,
        @Schema(description = "totalCreditos - totalDebitos") BigDecimal saldo,
        long qtdLancamentos,
        String moeda,
        @Schema(description = """
                Momento do ultimo lancamento refletido neste saldo. O consolidado e
                eventualmente consistente: lancamentos posteriores a este instante podem
                existir no livro e ainda nao estar somados aqui.""")
        Instant asOf
) {
    public static SaldoDiarioResponse de(SaldoDiarioView v) {
        return new SaldoDiarioResponse(v.merchantId(), v.data(), v.totalCreditos(), v.totalDebitos(),
                v.saldo(), v.qtdLancamentos(), v.moeda(), v.asOf());
    }
}
