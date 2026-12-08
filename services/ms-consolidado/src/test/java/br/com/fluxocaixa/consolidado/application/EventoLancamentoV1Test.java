package br.com.fluxocaixa.consolidado.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Teste de contrato do lado do CONSUMIDOR.
 *
 * Espelha o teste do ms-lancamentos: os dois servicos nao compartilham codigo, so o
 * schema. Se um campo mudar de nome la, o build quebra la; se o consumidor deixar de
 * tolerar campos novos, quebra aqui.
 */
class EventoLancamentoV1Test {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    @DisplayName("le o evento publicado pelo ms-lancamentos")
    void leEventoDoContratoV1() {
        var json = """
                {
                  "eventId": "7c2f2d3e-0000-4000-8000-000000000001",
                  "eventType": "LancamentoRegistrado",
                  "schemaVersion": 1,
                  "occurredAt": "2026-12-07T13:45:30.123456Z",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "lancamentoId": "7c2f2d3e-0000-4000-8000-000000000002",
                  "tipo": "CREDITO",
                  "valor": 1234.5600,
                  "moeda": "BRL",
                  "dataCompetencia": "2026-12-07",
                  "categoria": "VENDA_CARTAO"
                }
                """;

        var evento = mapper.readValue(json, EventoLancamentoV1.class);

        assertThat(evento.valido()).isTrue();
        assertThat(evento.tipo()).isEqualTo("CREDITO");
        assertThat(evento.valor()).isEqualByComparingTo("1234.56");
        assertThat(evento.dataCompetencia()).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(evento.merchantId())
                .isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        assertThat(evento.estornoDe()).isNull();
    }

    @Test
    @DisplayName("tolera campos novos: o produtor pode evoluir o evento sem quebrar o consumidor")
    void toleraCamposDesconhecidos() {
        var json = """
                {
                  "eventId": "7c2f2d3e-0000-4000-8000-000000000003",
                  "eventType": "LancamentoRegistrado",
                  "schemaVersion": 1,
                  "occurredAt": "2026-12-07T13:45:30Z",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "lancamentoId": "7c2f2d3e-0000-4000-8000-000000000004",
                  "tipo": "DEBITO",
                  "valor": 10.00,
                  "moeda": "BRL",
                  "dataCompetencia": "2026-12-07",
                  "canalDeOrigem": "APP_MOBILE",
                  "metadados": {"terminal": "POS-42"}
                }
                """;

        var evento = mapper.readValue(json, EventoLancamentoV1.class);

        assertThat(evento.valido()).isTrue();
        assertThat(evento.tipo()).isEqualTo("DEBITO");
    }

    @Test
    @DisplayName("evento incompleto e marcado invalido em vez de explodir no consumidor")
    void eventoIncompletoEInvalido() {
        var json = """
                {"eventId":"7c2f2d3e-0000-4000-8000-000000000005","eventType":"LancamentoRegistrado"}
                """;

        var evento = mapper.readValue(json, EventoLancamentoV1.class);

        assertThat(evento.valido()).isFalse();
    }
}
