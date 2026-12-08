package br.com.fluxocaixa.lancamentos.api;

import br.com.fluxocaixa.lancamentos.api.dto.LancamentoResponse;
import br.com.fluxocaixa.lancamentos.api.dto.PaginaResponse;
import br.com.fluxocaixa.lancamentos.application.LancamentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Superficie interna, consumida apenas pelo ms-consolidado durante um rebuild.
 * Exige o papel de servico (client credentials), nao o token de um comerciante.
 */
@RestController
@RequestMapping("/internal/v1/lancamentos")
@Tag(name = "Interno", description = "Backfill para reconstrucao do consolidado")
public class ReprocessamentoController {

    private final LancamentoService servico;

    public ReprocessamentoController(LancamentoService servico) {
        this.servico = servico;
    }

    @GetMapping
    @PreAuthorize("hasRole('SERVICO_INTERNO')")
    @Operation(summary = "Le lancamentos de um periodo para reconstrucao do read model")
    public PaginaResponse<LancamentoResponse> backfill(
            @RequestParam(required = false) UUID merchantId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "500") int tamanho) {

        var page = servico.consultarParaReprocessamento(merchantId, inicio, fim,
                PageRequest.of(pagina, Math.min(tamanho, 1000)));
        return PaginaResponse.de(page, LancamentoResponse::de);
    }
}
