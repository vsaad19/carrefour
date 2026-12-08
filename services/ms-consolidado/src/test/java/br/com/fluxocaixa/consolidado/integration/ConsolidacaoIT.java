package br.com.fluxocaixa.consolidado.integration;

import br.com.fluxocaixa.consolidado.infrastructure.persistence.SaldoDiarioRepository;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Caminho completo do consumo: evento no topico -> read model -> API.
 *
 * E o teste que sustenta as duas afirmacoes centrais do desenho: o consolidado se
 * atualiza sozinho a partir do evento, e reentregar o mesmo evento nao infla o saldo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConsolidacaoIT extends TestcontainersBase {

    private static final UUID MERCHANT = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final LocalDate DIA = LocalDate.of(2026, 11, 20);

    @Autowired MockMvc mvc;
    @Autowired SaldoDiarioRepository saldos;
    @Autowired JdbcTemplate jdbc;

    @Value("${app.kafka.topico-lancamentos}") String topico;

    private final String bootstrap = KAFKA.getBootstrapServers();

    @BeforeEach
    void limpar() {
        jdbc.execute("truncate table saldo_diario, evento_processado");
    }

    @Test
    @DisplayName("creditos e debitos do dia viram saldo consolidado")
    void consolidaCreditosEDebitos() {
        publicar(evento(UUID.randomUUID(), "CREDITO", "1000.00", DIA, null));
        publicar(evento(UUID.randomUUID(), "CREDITO", "500.50", DIA, null));
        publicar(evento(UUID.randomUUID(), "DEBITO", "300.25", DIA, null));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var saldo = saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA);
            assertThat(saldo).isPresent();
            assertThat(saldo.get().getQtdLancamentos()).isEqualTo(3);
            assertThat(saldo.get().getTotalCreditos()).isEqualByComparingTo("1500.50");
            assertThat(saldo.get().getTotalDebitos()).isEqualByComparingTo("300.25");
            assertThat(saldo.get().getSaldo()).isEqualByComparingTo("1200.25");
        });
    }

    @Test
    @DisplayName("reentregar o mesmo evento NAO soma duas vezes")
    void consumidorIdempotente() {
        var eventId = UUID.randomUUID();
        var payload = evento(eventId, "CREDITO", "250.00", DIA, null);

        publicar(payload);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA)).isPresent());

        // Mesma mensagem reentregue: e o que acontece num rebalance ou num replay.
        publicar(payload);
        publicar(payload);

        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var saldo = saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA).orElseThrow();
            assertThat(saldo.getQtdLancamentos()).isEqualTo(1);
            assertThat(saldo.getSaldo()).isEqualByComparingTo("250.00");
        });
    }

    @Test
    @DisplayName("o estorno devolve o saldo do dia original ao valor anterior")
    void estornoCompensaNoDiaOriginal() {
        var original = UUID.randomUUID();
        publicar(evento(UUID.randomUUID(), "CREDITO", "800.00", DIA, null));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA)).isPresent());

        publicar(eventoEstorno(UUID.randomUUID(), "DEBITO", "800.00", DIA, original));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var saldo = saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA).orElseThrow();
            assertThat(saldo.getSaldo()).isEqualByComparingTo("0.00");
            assertThat(saldo.getQtdLancamentos()).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("a API devolve o saldo do dia com o campo asOf")
    void apiDevolveSaldoComAsOf() throws Exception {
        publicar(evento(UUID.randomUUID(), "CREDITO", "42.00", DIA, null));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(saldos.findByMerchantIdAndDataCompetencia(MERCHANT, DIA)).isPresent());

        mvc.perform(autenticado(get("/api/v1/consolidado/" + DIA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldo").value(42.0))
                .andExpect(jsonPath("$.totalCreditos").value(42.0))
                .andExpect(jsonPath("$.qtdLancamentos").value(1))
                .andExpect(jsonPath("$.asOf").exists());
    }

    @Test
    @DisplayName("dia sem movimento retorna saldo zero, nao erro")
    void diaSemMovimento() throws Exception {
        mvc.perform(autenticado(get("/api/v1/consolidado/" + DIA.minusYears(1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldo").value(0))
                .andExpect(jsonPath("$.qtdLancamentos").value(0));
    }

    @Test
    @DisplayName("sem o papel de leitura a consulta e negada")
    void autorizacaoPorPapel() throws Exception {
        mvc.perform(get("/api/v1/consolidado/" + DIA)
                        .with(jwt()
                                .jwt(j -> j.claim("merchant_id", MERCHANT.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_OUTRO_PAPEL"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a serie do periodo acumula o saldo dos dias")
    void seriePorPeriodo() throws Exception {
        publicar(evento(UUID.randomUUID(), "CREDITO", "100.00", DIA, null));
        publicar(evento(UUID.randomUUID(), "CREDITO", "200.00", DIA.plusDays(1), null));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(saldos.findByMerchantIdAndDataCompetenciaBetweenOrderByDataCompetencia(
                        MERCHANT, DIA, DIA.plusDays(1))).hasSize(2));

        mvc.perform(autenticado(get("/api/v1/consolidado"))
                        .param("inicio", DIA.toString())
                        .param("fim", DIA.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saldoAcumulado").value(300.0))
                .andExpect(jsonPath("$.dias.length()").value(2));
    }

    private MockHttpServletRequestBuilder autenticado(MockHttpServletRequestBuilder builder) {
        return builder.with(jwt()
                .jwt(j -> j.claim("merchant_id", MERCHANT.toString())
                        .claim("roles", List.of("CONSOLIDADO_LEITURA")))
                .authorities(new SimpleGrantedAuthority("ROLE_CONSOLIDADO_LEITURA")));
    }

    private String evento(UUID eventId, String tipo, String valor, LocalDate data, UUID estornoDe) {
        return """
                {"eventId":"%s","eventType":"LancamentoRegistrado","schemaVersion":1,
                 "occurredAt":"%s","merchantId":"%s","lancamentoId":"%s","tipo":"%s",
                 "valor":%s,"moeda":"BRL","dataCompetencia":"%s"%s}
                """.formatted(eventId, Instant.now(), MERCHANT, UUID.randomUUID(), tipo,
                new BigDecimal(valor), data,
                estornoDe == null ? "" : ",\"estornoDe\":\"" + estornoDe + "\"");
    }

    private String eventoEstorno(UUID eventId, String tipo, String valor, LocalDate data, UUID estornoDe) {
        return evento(eventId, tipo, valor, data, estornoDe)
                .replace("LancamentoRegistrado", "LancamentoEstornado");
    }

    private void publicar(String payload) {
        var props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (var producer = new KafkaProducer<String, String>(props)) {
            producer.send(new ProducerRecord<>(topico, MERCHANT.toString(), payload));
            producer.flush();
        }
    }
}
