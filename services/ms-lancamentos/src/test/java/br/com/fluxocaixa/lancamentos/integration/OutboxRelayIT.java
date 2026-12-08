package br.com.fluxocaixa.lancamentos.integration;

import br.com.fluxocaixa.lancamentos.infrastructure.persistence.LancamentoRepository;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.OutboxEventRepository;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifica o caminho completo da escrita: API -> transacao -> outbox -> Kafka.
 *
 * E o teste que prova o desacoplamento: o lancamento e aceito e persistido antes de
 * qualquer contato com o broker, e a publicacao acontece depois, de forma assincrona.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OutboxRelayIT extends TestcontainersBase {

    private static final UUID MERCHANT = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired OutboxEventRepository outbox;
    @Autowired LancamentoRepository lancamentos;

    // O @ServiceConnection entrega os dados de conexao como bean, nao como property:
    // o endereco vem do proprio container.
    private final String bootstrap = KAFKA.getBootstrapServers();

    @Value("${app.kafka.topico-lancamentos}") String topico;

    @Test
    @DisplayName("o relay publica no Kafka o evento gravado pela transacao")
    void eventoChegaNoKafka() throws Exception {
        var chave = UUID.randomUUID().toString();

        mvc.perform(post("/api/v1/lancamentos")
                        .with(jwt()
                                .jwt(j -> j.claim("merchant_id", MERCHANT.toString())
                                        .claim("roles", List.of("LANCAMENTO_ESCRITA")))
                                .authorities(new SimpleGrantedAuthority("ROLE_LANCAMENTO_ESCRITA")))
                        .header("Idempotency-Key", chave)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tipo":"CREDITO","valor":777.25,"moeda":"BRL",
                                 "dataCompetencia":"%s","categoria":"VENDA"}
                                """.formatted(LocalDate.now())))
                .andExpect(status().isCreated());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(outbox.countByPublicadoEmIsNull())
                        .as("o relay precisa drenar a outbox")
                        .isZero());

        var mensagens = consumir(Duration.ofSeconds(20));

        assertThat(mensagens).isNotEmpty();
        var evento = mensagens.stream()
                .map(r -> json.readTree(r.value()))
                .filter(n -> MERCHANT.toString().equals(n.get("merchantId").asString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("evento do merchant nao chegou ao topico"));

        assertThat(evento.get("eventType").asString()).isEqualTo("LancamentoRegistrado");
        assertThat(evento.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(evento.get("tipo").asString()).isEqualTo("CREDITO");
        assertThat(evento.get("lancamentoId").asString()).isNotBlank();

        var chaveParticao = mensagens.stream()
                .filter(r -> MERCHANT.toString().equals(r.key()))
                .findFirst();
        assertThat(chaveParticao)
                .as("a chave de particao precisa ser o merchantId para preservar ordem por comerciante")
                .isPresent();
    }

    private List<ConsumerRecord<String, String>> consumir(Duration limite) {
        var props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "teste-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        var coletados = new ArrayList<ConsumerRecord<String, String>>();
        try (var consumer = new KafkaConsumer<String, String>(props)) {
            consumer.subscribe(List.of(topico));
            var fim = System.currentTimeMillis() + limite.toMillis();
            while (System.currentTimeMillis() < fim && coletados.isEmpty()) {
                consumer.poll(Duration.ofMillis(500)).forEach(coletados::add);
            }
        }
        return coletados;
    }
}
