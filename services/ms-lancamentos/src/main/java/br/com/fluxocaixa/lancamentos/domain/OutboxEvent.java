package br.com.fluxocaixa.lancamentos.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Transactional Outbox: o evento e gravado na MESMA transacao do lancamento.
 *
 * Sem isso havaria dual-write (banco + broker em passos separados) e, numa falha entre
 * os dois, o lancamento existiria sem evento — o consolidado ficaria permanentemente errado.
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "agregado_tipo", nullable = false, length = 60)
    private String agregadoTipo;

    @Column(name = "agregado_id", nullable = false)
    private UUID agregadoId;

    @Column(name = "tipo_evento", nullable = false, length = 60)
    private String tipoEvento;

    /** Chave de particao no Kafka: garante ordem por comerciante. */
    @Column(name = "chave_particao", nullable = false, length = 60)
    private String chaveParticao;

    @Column(name = "payload", nullable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    @Column(name = "publicado_em")
    private Instant publicadoEm;

    @Column(name = "tentativas", nullable = false)
    private int tentativas;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;

    protected OutboxEvent() {
    }

    public OutboxEvent(UUID agregadoId, String agregadoTipo, String tipoEvento,
                       String chaveParticao, String payload) {
        this.id = UUID.randomUUID();
        this.agregadoId = agregadoId;
        this.agregadoTipo = agregadoTipo;
        this.tipoEvento = tipoEvento;
        this.chaveParticao = chaveParticao;
        this.payload = payload;
        this.ocorridoEm = Instant.now();
        this.tentativas = 0;
    }

    public void marcarPublicado() {
        this.publicadoEm = Instant.now();
        this.ultimoErro = null;
    }

    public void registrarFalha(String erro) {
        this.tentativas++;
        this.ultimoErro = erro == null ? null : erro.substring(0, Math.min(erro.length(), 500));
    }

    public UUID getId() { return id; }
    public UUID getAgregadoId() { return agregadoId; }
    public String getAgregadoTipo() { return agregadoTipo; }
    public String getTipoEvento() { return tipoEvento; }
    public String getChaveParticao() { return chaveParticao; }
    public String getPayload() { return payload; }
    public Instant getOcorridoEm() { return ocorridoEm; }
    public Instant getPublicadoEm() { return publicadoEm; }
    public int getTentativas() { return tentativas; }
    public String getUltimoErro() { return ultimoErro; }
}
