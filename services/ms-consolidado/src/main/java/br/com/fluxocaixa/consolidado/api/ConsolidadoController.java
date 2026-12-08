package br.com.fluxocaixa.consolidado.api;

import br.com.fluxocaixa.consolidado.api.dto.SaldoDiarioResponse;
import br.com.fluxocaixa.consolidado.api.dto.SerieConsolidadaResponse;
import br.com.fluxocaixa.consolidado.application.ConsultaConsolidadoService;
import br.com.fluxocaixa.consolidado.infrastructure.security.MerchantAutenticado;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/consolidado")
@Tag(name = "Consolidado", description = "Relatorio de saldo diario (read model)")
public class ConsolidadoController {

    private final ConsultaConsolidadoService consulta;

    public ConsolidadoController(ConsultaConsolidadoService consulta) {
        this.consulta = consulta;
    }

    @GetMapping("/{data}")
    @PreAuthorize("hasRole('CONSOLIDADO_LEITURA')")
    @Operation(summary = "Saldo consolidado de um dia",
            description = """
                    Leitura servida pelo read model, sem tocar no servico de lancamentos.
                    Um dia sem movimento retorna saldo zero, nao 404.
                    """)
    public SaldoDiarioResponse doDia(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
            @AuthenticationPrincipal Jwt jwt) {
        return SaldoDiarioResponse.de(consulta.doDia(MerchantAutenticado.id(jwt), data));
    }

    @GetMapping
    @PreAuthorize("hasRole('CONSOLIDADO_LEITURA')")
    @Operation(summary = "Serie consolidada de um periodo, com saldo acumulado")
    public SerieConsolidadaResponse doPeriodo(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @AuthenticationPrincipal Jwt jwt) {

        var merchantId = MerchantAutenticado.id(jwt);
        var dias = consulta.doPeriodo(merchantId, inicio, fim);
        var acumulado = dias.stream()
                .map(d -> d.saldo())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new SerieConsolidadaResponse(merchantId, inicio, fim, acumulado,
                dias.stream().map(SaldoDiarioResponse::de).toList());
    }
}
