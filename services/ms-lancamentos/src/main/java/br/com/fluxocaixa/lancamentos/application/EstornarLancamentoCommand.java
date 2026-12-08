package br.com.fluxocaixa.lancamentos.application;

import java.util.UUID;

public record EstornarLancamentoCommand(UUID merchantId, UUID lancamentoId, String solicitante) {
}
