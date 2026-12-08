package br.com.fluxocaixa.lancamentos.infrastructure.messaging;

import br.com.fluxocaixa.lancamentos.domain.OutboxEvent;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.OutboxEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.TimeUnit;

/**
 * Relay da outbox: le os eventos ainda nao publicados e os entrega ao Kafka.
 *
 * Se o broker estiver fora do ar, as linhas simplesmente permanecem pendentes e sao
 * reenviadas no proximo ciclo — a API de lancamentos continua aceitando escrita o tempo todo.
 * A entrega e at-least-once; a deduplicacao e responsabilidade do consumidor.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final String topico;
    private final int lote;
    private final long timeoutSegundos;
    private final Counter publicados;
    private final Counter falhas;

    public OutboxRelay(OutboxEventRepository outbox,
                       KafkaTemplate<String, String> kafka,
                       MeterRegistry metricas,
                       @Value("${app.kafka.topico-lancamentos}") String topico,
                       @Value("${app.outbox.tamanho-lote:200}") int lote,
                       @Value("${app.outbox.timeout-envio-segundos:5}") long timeoutSegundos) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.topico = topico;
        this.lote = lote;
        this.timeoutSegundos = timeoutSegundos;
        this.publicados = Counter.builder("outbox.eventos.publicados").register(metricas);
        this.falhas = Counter.builder("outbox.eventos.falhas").register(metricas);
        metricas.gauge("outbox.eventos.pendentes", outbox, OutboxEventRepository::countByPublicadoEmIsNull);
    }

    @Scheduled(fixedDelayString = "${app.outbox.intervalo-ms:500}")
    @Transactional
    public void drenar() {
        var pendentes = outbox.buscarPendentes(lote);
        if (pendentes.isEmpty()) {
            return;
        }
        for (OutboxEvent evento : pendentes) {
            try {
                enviar(evento);
                evento.marcarPublicado();
                publicados.increment();
            } catch (Exception e) {
                evento.registrarFalha(e.getMessage());
                falhas.increment();
                log.warn("falha ao publicar evento outbox id={} tentativa={}",
                        evento.getId(), evento.getTentativas(), e);
            }
        }
        outbox.saveAll(pendentes);
    }

    private void enviar(OutboxEvent evento) throws Exception {
        var mensagem = MessageBuilder
                .withPayload(evento.getPayload())
                .setHeader(KafkaHeaders.TOPIC, topico)
                .setHeader(KafkaHeaders.KEY, evento.getChaveParticao())
                .setHeader("eventType", evento.getTipoEvento())
                .setHeader("schemaVersion", "1")
                .setHeader("outboxId", evento.getId().toString())
                .build();
        kafka.send(mensagem).get(timeoutSegundos, TimeUnit.SECONDS);
    }
}
