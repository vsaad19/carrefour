package br.com.fluxocaixa.lancamentos.domain;

import java.util.UUID;

public class LancamentoNaoEncontradoException extends RuntimeException {
    public LancamentoNaoEncontradoException(UUID id) {
        super("Lancamento nao encontrado: " + id);
    }
}
