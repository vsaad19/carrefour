package br.com.fluxocaixa.lancamentos.api.dto;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LancamentoResponse(
        UUID id,
        UUID merchantId,
        String tipo,
        BigDecimal valor,
        BigDecimal valorComSinal,
        String moeda,
        LocalDate dataCompetencia,
        String descricao,
        String categoria,
        UUID estornoDe,
        Instant criadoEm
) {
    public static LancamentoResponse de(Lancamento l) {
        return new LancamentoResponse(l.getId(), l.getMerchantId(), l.getTipo().name(), l.getValor(),
                l.valorComSinal(), l.getMoeda(), l.getDataCompetencia(), l.getDescricao(),
                l.getCategoria(), l.getEstornoDe(), l.getCriadoEm());
    }
}
