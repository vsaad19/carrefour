package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.infrastructure.client.LancamentosClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.CacheManager;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Reconstrucao do read model a partir do livro de lancamentos.
 *
 * Existe porque o consolidado e descartavel: qualquer divergencia, bug de agregacao ou
 * perda de mensagem se resolve apagando o periodo e recalculando — sem tocar na fonte da verdade.
 *
 * @ConcurrencyLimit(1) serializa a operacao: dois rebuilds simultaneos do mesmo periodo
 * somariam os lancamentos em dobro.
 */
@Service
public class ReprocessamentoService {

    private static final Logger log = LoggerFactory.getLogger(ReprocessamentoService.class);
    private static final int TAMANHO_PAGINA = 500;
    private static final int LIMITE_PAGINAS = 10_000;

    private final LancamentosClient client;
    private final EscritaConsolidadoService escrita;
    private final CacheManager caches;

    public ReprocessamentoService(LancamentosClient client,
                                  EscritaConsolidadoService escrita,
                                  CacheManager caches) {
        this.client = client;
        this.escrita = escrita;
        this.caches = caches;
    }

    @ConcurrencyLimit(1)
    public Relatorio reprocessar(UUID merchantId, LocalDate inicio, LocalDate fim) {
        log.info("reprocessamento iniciado merchant={} periodo={}..{}", merchantId, inicio, fim);
        var removidos = escrita.limparPeriodo(merchantId, inicio, fim);
        log.info("saldos removidos para reconstrucao: {}", removidos);

        long total = 0;
        for (int pagina = 0; pagina < LIMITE_PAGINAS; pagina++) {
            var resposta = client.backfill(merchantId, inicio, fim, pagina, TAMANHO_PAGINA);
            if (resposta == null || resposta.conteudo() == null || resposta.conteudo().isEmpty()) {
                break;
            }
            escrita.aplicarLote(resposta.conteudo());
            total += resposta.conteudo().size();
            if (pagina >= resposta.totalPaginas() - 1) {
                break;
            }
        }

        var cache = caches.getCache("saldo-diario");
        if (cache != null) {
            cache.clear();
        }
        log.info("reprocessamento concluido merchant={} lancamentos={}", merchantId, total);
        return new Relatorio(merchantId, inicio, fim, total);
    }

    public record Relatorio(UUID merchantId, LocalDate inicio, LocalDate fim, long lancamentosProcessados) {
    }
}
