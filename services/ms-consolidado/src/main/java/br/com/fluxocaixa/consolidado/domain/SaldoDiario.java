package br.com.fluxocaixa.consolidado.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Projecao (read model) do consolidado diario.
 *
 * NAO e fonte da verdade: pode ser apagada e reconstruida integralmente a partir do
 * livro de lancamentos. Essa propriedade e o que permite tratar divergencia como
 * incidente operacional, e nao como perda de dado.
 */
@Entity
@Table(name = "saldo_diario")
@IdClass(SaldoDiario.Chave.class)
public class SaldoDiario {

    @Id
    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Id
    @Column(name = "data_competencia", nullable = false)
    private LocalDate dataCompetencia;

    @Column(name = "total_creditos", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalCreditos;

    @Column(name = "total_debitos", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalDebitos;

    @Column(name = "saldo", nullable = false, precision = 19, scale = 4)
    private BigDecimal saldo;

    @Column(name = "qtd_lancamentos", nullable = false)
    private long qtdLancamentos;

    @Column(name = "moeda", nullable = false, length = 3)
    private String moeda;

    /** Momento do ultimo evento aplicado — exposto na API como asOf. */
    @Column(name = "atualizado_em", nullable = false)
    private Instant atualizadoEm;

    protected SaldoDiario() {
    }

    public SaldoDiario(UUID merchantId, LocalDate dataCompetencia, String moeda) {
        this.merchantId = merchantId;
        this.dataCompetencia = dataCompetencia;
        this.moeda = moeda;
        this.totalCreditos = BigDecimal.ZERO;
        this.totalDebitos = BigDecimal.ZERO;
        this.saldo = BigDecimal.ZERO;
        this.qtdLancamentos = 0;
        this.atualizadoEm = Instant.now();
    }

    public static SaldoDiario vazio(UUID merchantId, LocalDate data, String moeda) {
        return new SaldoDiario(merchantId, data, moeda);
    }

    public UUID getMerchantId() { return merchantId; }
    public LocalDate getDataCompetencia() { return dataCompetencia; }
    public BigDecimal getTotalCreditos() { return totalCreditos; }
    public BigDecimal getTotalDebitos() { return totalDebitos; }
    public BigDecimal getSaldo() { return saldo; }
    public long getQtdLancamentos() { return qtdLancamentos; }
    public String getMoeda() { return moeda; }
    public Instant getAtualizadoEm() { return atualizadoEm; }

    public static class Chave implements Serializable {
        private UUID merchantId;
        private LocalDate dataCompetencia;

        public Chave() {
        }

        public Chave(UUID merchantId, LocalDate dataCompetencia) {
            this.merchantId = merchantId;
            this.dataCompetencia = dataCompetencia;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Chave chave)) return false;
            return Objects.equals(merchantId, chave.merchantId)
                    && Objects.equals(dataCompetencia, chave.dataCompetencia);
        }

        @Override
        public int hashCode() {
            return Objects.hash(merchantId, dataCompetencia);
        }
    }
}
