package br.com.fluxocaixa.lancamentos.domain;

import java.math.BigDecimal;

public enum TipoLancamento {
    CREDITO(BigDecimal.ONE),
    DEBITO(BigDecimal.valueOf(-1));

    private final BigDecimal sinal;

    TipoLancamento(BigDecimal sinal) {
        this.sinal = sinal;
    }

    public BigDecimal aplicarSinal(BigDecimal valor) {
        return valor.multiply(sinal);
    }

    public TipoLancamento inverso() {
        return this == CREDITO ? DEBITO : CREDITO;
    }
}
