package br.com.fluxocaixa.lancamentos.api;

import br.com.fluxocaixa.lancamentos.application.LancamentoService;
import br.com.fluxocaixa.lancamentos.infrastructure.security.MerchantAutenticado;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/fechamentos")
@Tag(name = "Fechamento", description = "Encerramento do dia no livro de lancamentos")
public class FechamentoController {

    private final LancamentoService servico;

    public FechamentoController(LancamentoService servico) {
        this.servico = servico;
    }

    @PostMapping("/{data}")
    @PreAuthorize("hasRole('LANCAMENTO_FECHAMENTO')")
    @Operation(summary = "Fecha o dia",
            description = "Depois do fechamento o dia fica imutavel; ajustes devem ser lancados na data corrente.")
    public ResponseEntity<Void> fechar(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
            @AuthenticationPrincipal Jwt jwt) {
        servico.fecharDia(MerchantAutenticado.id(jwt), data, MerchantAutenticado.solicitante(jwt));
        return ResponseEntity.noContent().build();
    }
}
