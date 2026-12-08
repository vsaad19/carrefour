package br.com.fluxocaixa.lancamentos.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Marca um dia como encerrado para um comerciante. Depois do fechamento o dia vira
 * imutavel: ajustes precisam ser lancados na data corrente, o que mantem o consolidado
 * historico estavel e auditavel.
 */
@Entity
@Table(name = "fechamento_diario")
@IdClass(FechamentoDiario.Chave.class)
public class FechamentoDiario {

    @Id
    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Id
    @Column(name = "data_competencia", nullable = false)
    private LocalDate dataCompetencia;

    @Column(name = "fechado_em", nullable = false)
    private Instant fechadoEm;

    @Column(name = "fechado_por", length = 120)
    private String fechadoPor;

    protected FechamentoDiario() {
    }

    public FechamentoDiario(UUID merchantId, LocalDate dataCompetencia, String fechadoPor) {
        this.merchantId = merchantId;
        this.dataCompetencia = dataCompetencia;
        this.fechadoEm = Instant.now();
        this.fechadoPor = fechadoPor;
    }

    public UUID getMerchantId() { return merchantId; }
    public LocalDate getDataCompetencia() { return dataCompetencia; }
    public Instant getFechadoEm() { return fechadoEm; }
    public String getFechadoPor() { return fechadoPor; }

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
