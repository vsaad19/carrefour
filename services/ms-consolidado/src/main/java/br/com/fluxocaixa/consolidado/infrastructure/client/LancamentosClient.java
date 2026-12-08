package br.com.fluxocaixa.consolidado.infrastructure.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

/**
 * Cliente do ms-lancamentos, usado SOMENTE no rebuild do read model.
 *
 * O caminho normal (evento Kafka) nao depende deste cliente — e por isso que o
 * ms-lancamentos pode estar fora do ar sem afetar a leitura do consolidado.
 *
 * @Retryable (Spring Framework 7) cobre a indisponibilidade transitoria durante um
 * rebuild longo, com backoff exponencial para nao amplificar a carga do servico ja degradado.
 */
@Component
public class LancamentosClient {

    private static final Logger log = LoggerFactory.getLogger(LancamentosClient.class);

    private final RestClient http;

    public LancamentosClient(RestClient lancamentosRestClient) {
        this.http = lancamentosRestClient;
    }

    @Retryable(includes = RestClientException.class, maxRetries = 3,
            delay = 500, multiplier = 2.0, maxDelay = 8_000, jitter = 200,
            timeUnit = TimeUnit.MILLISECONDS)
    public PaginaLancamentos backfill(UUID merchantId, LocalDate inicio, LocalDate fim, int pagina, int tamanho) {
        log.debug("backfill merchant={} periodo={}..{} pagina={}", merchantId, inicio, fim, pagina);
        return http.get()
                .uri(uri -> {
                    var b = uri.path("/internal/v1/lancamentos")
                            .queryParam("inicio", inicio)
                            .queryParam("fim", fim)
                            .queryParam("pagina", pagina)
                            .queryParam("tamanho", tamanho);
                    if (merchantId != null) {
                        b.queryParam("merchantId", merchantId);
                    }
                    return b.build();
                })
                .retrieve()
                .body(PaginaLancamentos.class);
    }
}
