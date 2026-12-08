package br.com.fluxocaixa.lancamentos.api;

import br.com.fluxocaixa.lancamentos.api.dto.LancamentoResponse;
import br.com.fluxocaixa.lancamentos.api.dto.PaginaResponse;
import br.com.fluxocaixa.lancamentos.api.dto.RegistrarLancamentoRequest;
import br.com.fluxocaixa.lancamentos.application.EstornarLancamentoCommand;
import br.com.fluxocaixa.lancamentos.application.LancamentoService;
import br.com.fluxocaixa.lancamentos.application.RegistrarLancamentoCommand;
import br.com.fluxocaixa.lancamentos.infrastructure.security.MerchantAutenticado;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/lancamentos")
@Tag(name = "Lancamentos", description = "Livro de lancamentos do fluxo de caixa (fonte da verdade)")
public class LancamentoController {

    private final LancamentoService servico;

    public LancamentoController(LancamentoService servico) {
        this.servico = servico;
    }

    @PostMapping
    @PreAuthorize("hasRole('LANCAMENTO_ESCRITA')")
    @Operation(summary = "Registra um lancamento",
            description = """
                    Requer o header Idempotency-Key. Repetir a mesma chave devolve 200 com o
                    lancamento original em vez de criar um novo, o que torna o retry do cliente seguro.
                    A resposta nao depende do servico de consolidado.
                    """)
    public ResponseEntity<LancamentoResponse> registrar(
            @RequestHeader("Idempotency-Key") @NotBlank
            @Parameter(description = "Chave unica da operacao, gerada pelo cliente") String idempotencyKey,
            @Valid @RequestBody RegistrarLancamentoRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        var comando = new RegistrarLancamentoCommand(
                MerchantAutenticado.id(jwt), request.tipo(), request.valor(), request.moedaOuPadrao(),
                request.dataCompetencia(), request.descricao(), request.categoria(),
                idempotencyKey, MerchantAutenticado.solicitante(jwt));

        var resultado = servico.registrar(comando);
        var corpo = LancamentoResponse.de(resultado.lancamento());

        if (!resultado.criado()) {
            return ResponseEntity.ok(corpo);
        }
        var local = UriComponentsBuilder.fromPath("/api/v1/lancamentos/{id}")
                .buildAndExpand(corpo.id()).toUri();
        return ResponseEntity.created(local).body(corpo);
    }

    @PostMapping("/{id}/estorno")
    @PreAuthorize("hasRole('LANCAMENTO_ESCRITA')")
    @Operation(summary = "Estorna um lancamento",
            description = "Gera um contra-lancamento na mesma data de competencia. O original permanece intacto.")
    public ResponseEntity<LancamentoResponse> estornar(@PathVariable UUID id,
                                                       @AuthenticationPrincipal Jwt jwt) {
        var resultado = servico.estornar(new EstornarLancamentoCommand(
                MerchantAutenticado.id(jwt), id, MerchantAutenticado.solicitante(jwt)));
        var corpo = LancamentoResponse.de(resultado.lancamento());
        return resultado.criado() ? ResponseEntity.status(201).body(corpo) : ResponseEntity.ok(corpo);
    }

    @GetMapping
    @PreAuthorize("hasRole('LANCAMENTO_LEITURA')")
    @Operation(summary = "Lista lancamentos do comerciante autenticado por periodo")
    public PaginaResponse<LancamentoResponse> listar(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "50") int tamanho,
            @AuthenticationPrincipal Jwt jwt) {

        var page = servico.consultar(MerchantAutenticado.id(jwt), dataInicio, dataFim,
                PageRequest.of(pagina, Math.min(tamanho, 200)));
        return PaginaResponse.de(page, LancamentoResponse::de);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('LANCAMENTO_LEITURA')")
    @Operation(summary = "Consulta um lancamento")
    public LancamentoResponse buscar(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return LancamentoResponse.de(servico.buscar(MerchantAutenticado.id(jwt), id));
    }
}
