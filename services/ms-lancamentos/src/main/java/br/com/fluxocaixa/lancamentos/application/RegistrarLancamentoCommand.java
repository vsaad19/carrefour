package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RegistrarLancamentoCommand(
        UUID merchantId,
        TipoLancamento tipo,
        BigDecimal valor,
        String moeda,
        LocalDate dataCompetencia,
        String descricao,
        String categoria,
        String idempotencyKey,
        String solicitante
) {
}
