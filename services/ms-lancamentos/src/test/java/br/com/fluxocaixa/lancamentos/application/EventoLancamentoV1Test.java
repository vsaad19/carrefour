package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.TipoLancamento;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Teste de contrato do lado do PRODUTOR.
 *
 * O consumidor so sobrevive a uma mudanca de schema se os campos obrigatorios
 * continuarem presentes com o mesmo nome e o mesmo significado. Remover ou renomear
 * um campo aqui quebraria o ms-consolidado em producao — este teste faz a quebra
 * aparecer no build, antes do deploy.
 */
class EventoLancamentoV1Test {

    private static final Set<String> CAMPOS_OBRIGATORIOS = Set.of(
            "eventId", "eventType", "schemaVersion", "occurredAt", "merchantId",
            "lancamentoId", "tipo", "valor", "moeda", "dataCompetencia");

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    @DisplayName("o evento publicado carrega todos os campos do contrato v1")
    void contratoDoEvento() {
        var lancamento = Lancamento.novo(UUID.randomUUID(), TipoLancamento.DEBITO,
                new BigDecimal("1234.5600"), "BRL", LocalDate.of(2026, 12, 7),
                "pagamento fornecedor", "FORNECEDOR", "chave-contrato", "operador");

        var evento = EventoLancamentoV1.de(lancamento, "LancamentoRegistrado");
        var json = mapper.writeValueAsString(evento);
        var arvore = mapper.readTree(json);

        assertThat(arvore.propertyNames()).containsAll(CAMPOS_OBRIGATORIOS);
        assertThat(arvore.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(arvore.get("eventType").asString()).isEqualTo("LancamentoRegistrado");
        assertThat(arvore.get("tipo").asString()).isEqualTo("DEBITO");
    }

    @Test
    @DisplayName("o evento sobrevive a um round-trip sem perder precisao monetaria nem a data")
    void roundTripPreservaValorEData() {
        var lancamento = Lancamento.novo(UUID.randomUUID(), TipoLancamento.CREDITO,
                new BigDecimal("0.1235"), "BRL", LocalDate.of(2026, 3, 1),
                null, null, "chave-roundtrip", "operador");

        var original = EventoLancamentoV1.de(lancamento, "LancamentoRegistrado");
        var json = mapper.writeValueAsString(original);
        var lido = mapper.readValue(json, EventoLancamentoV1.class);

        assertThat(lido.valor()).isEqualByComparingTo("0.1235");
        assertThat(lido.dataCompetencia()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(lido.lancamentoId()).isEqualTo(original.lancamentoId());
        assertThat(lido.merchantId()).isEqualTo(original.merchantId());
    }

    @Test
    @DisplayName("o evento de estorno aponta para o lancamento original e inverte o tipo")
    void eventoDeEstorno() {
        var original = Lancamento.novo(UUID.randomUUID(), TipoLancamento.CREDITO,
                new BigDecimal("10.00"), "BRL", LocalDate.now(), null, null, "k", "op");
        var estorno = original.estornar("op");

        var evento = EventoLancamentoV1.de(estorno, "LancamentoEstornado");

        assertThat(evento.estornoDe()).isEqualTo(original.getId());
        assertThat(evento.tipo()).isEqualTo("DEBITO");
        assertThat(evento.dataCompetencia()).isEqualTo(original.getDataCompetencia());
    }
}
