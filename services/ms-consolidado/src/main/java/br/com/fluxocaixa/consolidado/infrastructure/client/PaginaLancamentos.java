package br.com.fluxocaixa.consolidado.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaginaLancamentos(
        List<LancamentoLido> conteudo,
        int pagina,
        int tamanho,
        long totalElementos,
        int totalPaginas
) {
}
