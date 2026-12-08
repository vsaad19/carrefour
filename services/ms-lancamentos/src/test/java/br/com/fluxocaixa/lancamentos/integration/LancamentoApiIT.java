package br.com.fluxocaixa.lancamentos.integration;

import br.com.fluxocaixa.lancamentos.infrastructure.persistence.LancamentoRepository;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LancamentoApiIT extends TestcontainersBase {

    private static final UUID MERCHANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OUTRO_MERCHANT = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final List<String> PAPEIS =
            List.of("LANCAMENTO_ESCRITA", "LANCAMENTO_LEITURA", "LANCAMENTO_FECHAMENTO");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired LancamentoRepository lancamentos;
    @Autowired OutboxEventRepository outbox;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void limpar() {
        // TRUNCATE em vez de deleteAll(): lancamento referencia a si mesma pelo estorno,
        // entao a ordem de delete por entidade esbarra na foreign key.
        jdbc.execute("truncate table lancamento, outbox_event, fechamento_diario cascade");
    }

    @Test
    @DisplayName("registra o lancamento e grava o evento na outbox na mesma transacao")
    void registraEGravaOutbox() throws Exception {
        var chave = UUID.randomUUID().toString();

        mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", chave)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "1500.50", LocalDate.now())))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.tipo").value("CREDITO"))
                .andExpect(jsonPath("$.valorComSinal").value(1500.50))
                .andExpect(jsonPath("$.merchantId").value(MERCHANT.toString()));

        assertThat(lancamentos.count()).isEqualTo(1);
        assertThat(outbox.count())
                .as("o evento precisa existir junto com o lancamento, sem dual-write")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("repetir a Idempotency-Key devolve o mesmo lancamento, sem duplicar")
    void idempotencia() throws Exception {
        var chave = UUID.randomUUID().toString();
        var payload = corpo("DEBITO", "80.00", LocalDate.now());

        var primeira = mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", chave)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        var segunda = mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", chave)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        var idPrimeira = json.readTree(primeira).get("id").asString();
        var idSegunda = json.readTree(segunda).get("id").asString();

        assertThat(idSegunda).isEqualTo(idPrimeira);
        assertThat(lancamentos.count()).isEqualTo(1);
        assertThat(outbox.count())
                .as("o retry do cliente nao pode gerar um segundo evento")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("estorno gera contra-lancamento na data original e e idempotente")
    void estorno() throws Exception {
        var dataOriginal = LocalDate.now().minusDays(2);
        var criado = mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "200.00", dataOriginal)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        var id = json.readTree(criado).get("id").asString();

        var estorno = mvc.perform(autenticado(post("/api/v1/lancamentos/" + id + "/estorno"), MERCHANT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo").value("DEBITO"))
                .andExpect(jsonPath("$.estornoDe").value(id))
                .andExpect(jsonPath("$.dataCompetencia").value(dataOriginal.toString()))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(autenticado(post("/api/v1/lancamentos/" + id + "/estorno"), MERCHANT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(json.readTree(estorno).get("id").asString()));

        assertThat(lancamentos.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("um comerciante nao enxerga lancamento de outro")
    void isolamentoMultiTenant() throws Exception {
        var criado = mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "10.00", LocalDate.now())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        var id = json.readTree(criado).get("id").asString();

        mvc.perform(autenticado(get("/api/v1/lancamentos/" + id), OUTRO_MERCHANT))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("depois do fechamento o dia recusa novos lancamentos")
    void diaFechado() throws Exception {
        var data = LocalDate.now().minusDays(1);

        mvc.perform(autenticado(post("/api/v1/fechamentos/" + data), MERCHANT))
                .andExpect(status().isNoContent());

        mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "10.00", data)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("valor nao positivo e recusado na borda")
    void valorInvalido() throws Exception {
        mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "-5.00", LocalDate.now())))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("token sem o papel de escrita nao registra lancamento")
    void autorizacaoPorPapel() throws Exception {
        mvc.perform(autenticado(post("/api/v1/lancamentos"), MERCHANT, List.of("LANCAMENTO_LEITURA"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corpo("CREDITO", "10.00", LocalDate.now())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("sem token a API nao responde dado nenhum")
    void exigeAutenticacao() throws Exception {
        mvc.perform(get("/api/v1/lancamentos")
                        .param("dataInicio", LocalDate.now().toString())
                        .param("dataFim", LocalDate.now().toString()))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder autenticado(MockHttpServletRequestBuilder builder, UUID merchantId) {
        return autenticado(builder, merchantId, PAPEIS);
    }

    /**
     * O postprocessor jwt() do spring-security-test nao passa pelo JwtAuthenticationConverter
     * da aplicacao, entao as autoridades sao declaradas aqui a partir da mesma lista de papeis
     * — o teste continua expressando "quem pode o que" em termos de papel.
     */
    private MockHttpServletRequestBuilder autenticado(MockHttpServletRequestBuilder builder,
                                                      UUID merchantId, List<String> papeis) {
        return builder.with(jwt()
                .jwt(j -> j.claim("merchant_id", merchantId.toString())
                        .claim("preferred_username", "teste")
                        .claim("roles", papeis))
                .authorities(papeis.stream()
                        .map(p -> new SimpleGrantedAuthority("ROLE_" + p))
                        .toArray(SimpleGrantedAuthority[]::new)));
    }

    private String corpo(String tipo, String valor, LocalDate data) {
        return """
                {"tipo":"%s","valor":%s,"moeda":"BRL","dataCompetencia":"%s",
                 "descricao":"teste","categoria":"TESTE"}
                """.formatted(tipo, valor, data);
    }
}
