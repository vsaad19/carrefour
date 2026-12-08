package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.domain.SaldoDiario;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Representacao de leitura, desacoplada da entidade JPA.
 *
 * E o que vai para o cache: guardar a entidade gerenciada no Redis acoplaria o formato
 * do cache ao mapeamento do banco e traria lazy loading para dentro da serializacao.
 */
public record SaldoDiarioView(
        UUID merchantId,
        LocalDate data,
        BigDecimal totalCreditos,
        BigDecimal totalDebitos,
        BigDecimal saldo,
        long qtdLancamentos,
        String moeda,
        Instant asOf
) implements Serializable {

    public static SaldoDiarioView de(SaldoDiario s) {
        return new SaldoDiarioView(s.getMerchantId(), s.getDataCompetencia(), s.getTotalCreditos(),
                s.getTotalDebitos(), s.getSaldo(), s.getQtdLancamentos(), s.getMoeda(), s.getAtualizadoEm());
    }

    public static SaldoDiarioView vazio(UUID merchantId, LocalDate data) {
        return new SaldoDiarioView(merchantId, data, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, "BRL", Instant.EPOCH);
    }
}
