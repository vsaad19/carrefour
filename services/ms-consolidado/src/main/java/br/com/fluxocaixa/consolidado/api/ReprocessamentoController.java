package br.com.fluxocaixa.consolidado.api;

import br.com.fluxocaixa.consolidado.api.dto.ReprocessarRequest;
import br.com.fluxocaixa.consolidado.application.ReprocessamentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/consolidado/reprocessamentos")
@Tag(name = "Reprocessamento", description = "Reconstrucao do read model a partir do livro de lancamentos")
public class ReprocessamentoController {

    private final ReprocessamentoService servico;

    public ReprocessamentoController(ReprocessamentoService servico) {
        this.servico = servico;
    }

    @PostMapping
    @PreAuthorize("hasRole('CONSOLIDADO_ADMIN')")
    @Operation(summary = "Reconstroi o consolidado de um periodo",
            description = """
                    Apaga os saldos do periodo e os recalcula a partir dos lancamentos.
                    Operacao administrativa, serializada: so um reprocessamento roda por vez.
                    """)
    public ResponseEntity<ReprocessamentoService.Relatorio> reprocessar(
            @Valid @RequestBody ReprocessarRequest request) {
        return ResponseEntity.accepted()
                .body(servico.reprocessar(request.merchantId(), request.inicio(), request.fim()));
    }
}
