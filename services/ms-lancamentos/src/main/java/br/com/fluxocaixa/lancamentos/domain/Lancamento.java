package br.com.fluxocaixa.lancamentos.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Agregado raiz do contexto de Lancamentos.
 *
 * O livro de lancamentos e imutavel: um lancamento nunca e alterado nem removido.
 * Um erro e corrigido por um contra-lancamento (estorno), preservando a trilha de auditoria
 * e permitindo que o consolidado seja reconstruido por replay a qualquer momento.
 */
@Entity
@Table(name = "lancamento")
public class Lancamento {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private UUID merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 10, updatable = false)
    private TipoLancamento tipo;

    /** Sempre positivo. O sentido (entrada/saida) e dado por {@link #tipo}. */
    @Column(name = "valor", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal valor;

    @Column(name = "moeda", nullable = false, length = 3, updatable = false)
    private String moeda;

    @Column(name = "data_competencia", nullable = false, updatable = false)
    private LocalDate dataCompetencia;

    @Column(name = "descricao", length = 255)
    private String descricao;

    @Column(name = "categoria", length = 60)
    private String categoria;

    @Column(name = "idempotency_key", nullable = false, length = 120, updatable = false)
    private String idempotencyKey;

    @Column(name = "estorno_de", updatable = false)
    private UUID estornoDe;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "criado_por", length = 120, updatable = false)
    private String criadoPor;

    protected Lancamento() {
        // JPA
    }

    private Lancamento(UUID id, UUID merchantId, TipoLancamento tipo, BigDecimal valor, String moeda,
                       LocalDate dataCompetencia, String descricao, String categoria,
                       String idempotencyKey, UUID estornoDe, Instant criadoEm, String criadoPor) {
        this.id = id;
        this.merchantId = merchantId;
        this.tipo = tipo;
        this.valor = valor;
        this.moeda = moeda;
        this.dataCompetencia = dataCompetencia;
        this.descricao = descricao;
        this.categoria = categoria;
        this.idempotencyKey = idempotencyKey;
        this.estornoDe = estornoDe;
        this.criadoEm = criadoEm;
        this.criadoPor = criadoPor;
    }

    public static Lancamento novo(UUID merchantId, TipoLancamento tipo, BigDecimal valor, String moeda,
                                  LocalDate dataCompetencia, String descricao, String categoria,
                                  String idempotencyKey, String criadoPor) {
        validar(merchantId, tipo, valor, moeda, dataCompetencia, idempotencyKey);
        return new Lancamento(UUID.randomUUID(), merchantId, tipo, valor.setScale(4, java.math.RoundingMode.UNNECESSARY),
                moeda.toUpperCase(), dataCompetencia, descricao, categoria, idempotencyKey, null,
                Instant.now(), criadoPor);
    }

    /**
     * Gera o contra-lancamento. O estorno herda a data de competencia do original para que
     * o consolidado do dia afetado volte ao valor correto, e nao o do dia em que foi solicitado.
     */
    public Lancamento estornar(String criadoPor) {
        if (this.estornoDe != null) {
            throw new RegraDeNegocioException("Um lancamento de estorno nao pode ser estornado");
        }
        return new Lancamento(UUID.randomUUID(), this.merchantId, this.tipo.inverso(), this.valor, this.moeda,
                this.dataCompetencia, "Estorno de " + this.id, this.categoria,
                chaveDeEstorno(this.id), this.id, Instant.now(), criadoPor);
    }

    public static String chaveDeEstorno(UUID lancamentoId) {
        return "estorno:" + lancamentoId;
    }

    private static void validar(UUID merchantId, TipoLancamento tipo, BigDecimal valor, String moeda,
                                LocalDate dataCompetencia, String idempotencyKey) {
        if (merchantId == null) {
            throw new RegraDeNegocioException("merchantId e obrigatorio");
        }
        if (tipo == null) {
            throw new RegraDeNegocioException("tipo e obrigatorio");
        }
        if (valor == null || valor.compareTo(BigDecimal.ZERO) <= 0) {
            throw new RegraDeNegocioException("valor deve ser maior que zero");
        }
        if (valor.scale() > 4) {
            throw new RegraDeNegocioException("valor aceita no maximo 4 casas decimais");
        }
        if (moeda == null || moeda.length() != 3) {
            throw new RegraDeNegocioException("moeda deve seguir o padrao ISO-4217 (3 letras)");
        }
        if (dataCompetencia == null) {
            throw new RegraDeNegocioException("dataCompetencia e obrigatoria");
        }
        if (dataCompetencia.isAfter(LocalDate.now().plusDays(1))) {
            throw new RegraDeNegocioException("dataCompetencia nao pode ser futura");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new RegraDeNegocioException("Idempotency-Key e obrigatorio");
        }
    }

    public BigDecimal valorComSinal() {
        return tipo.aplicarSinal(valor);
    }

    public boolean ehEstorno() {
        return estornoDe != null;
    }

    public UUID getId() { return id; }
    public UUID getMerchantId() { return merchantId; }
    public TipoLancamento getTipo() { return tipo; }
    public BigDecimal getValor() { return valor; }
    public String getMoeda() { return moeda; }
    public LocalDate getDataCompetencia() { return dataCompetencia; }
    public String getDescricao() { return descricao; }
    public String getCategoria() { return categoria; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public UUID getEstornoDe() { return estornoDe; }
    public Instant getCriadoEm() { return criadoEm; }
    public String getCriadoPor() { return criadoPor; }
}
