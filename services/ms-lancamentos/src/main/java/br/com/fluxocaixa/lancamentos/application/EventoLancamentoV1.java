package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Contrato publico do evento (schema em docs/contracts/lancamento-evento-v1.schema.json).
 *
 * E deliberadamente uma COPIA do record equivalente no ms-consolidado, e nao uma
 * biblioteca compartilhada: uma lib comum acoplaria o ciclo de release dos dois
 * bounded contexts e um deles nao poderia evoluir sem o outro. O acoplamento aceito
 * e o do schema versionado, verificado por teste de contrato nos dois lados.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventoLancamentoV1(
        UUID eventId,
        String eventType,
        int schemaVersion,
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

    public static final int VERSAO_ATUAL = 1;

    public static EventoLancamentoV1 de(Lancamento lancamento, String tipoEvento) {
        return new EventoLancamentoV1(
                UUID.randomUUID(),
                tipoEvento,
                VERSAO_ATUAL,
                lancamento.getCriadoEm(),
                lancamento.getMerchantId(),
                lancamento.getId(),
                lancamento.getTipo().name(),
                lancamento.getValor(),
                lancamento.getMoeda(),
                lancamento.getDataCompetencia(),
                lancamento.getCategoria(),
                lancamento.getEstornoDe());
    }
}
