package br.com.fluxocaixa.consolidado.infrastructure.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Optional;

@Configuration
public class RestClientConfig {

    /**
     * Timeouts explicitos sao obrigatorios: sem eles uma chamada pendurada segura a
     * thread do rebuild indefinidamente. O token do solicitante e propagado para que o
     * ms-lancamentos aplique sua propria autorizacao — nenhum segredo adicional circula.
     */
    @Bean
    RestClient lancamentosRestClient(RestClient.Builder builder,
                                     @Value("${app.lancamentos.url}") String baseUrl,
                                     @Value("${app.lancamentos.timeout-conexao-ms:2000}") long conexao,
                                     @Value("${app.lancamentos.timeout-leitura-ms:10000}") long leitura) {

        var settings = HttpClientSettings.defaults()
                .withTimeouts(Duration.ofMillis(conexao), Duration.ofMillis(leitura));

        return builder
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .requestInitializer(request -> tokenAtual()
                        .ifPresent(token -> request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + token)))
                .build();
    }

    private Optional<String> tokenAtual() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return Optional.of(jwt.getToken().getTokenValue());
        }
        return Optional.empty();
    }
}
