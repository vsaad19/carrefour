package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    /**
     * Retry com backoff exponencial e, no fim, DLT.
     *
     * Sem a DLT uma unica mensagem malformada ("poison pill") bloquearia a particao
     * para sempre e o consolidado de todos os comerciantes daquela particao pararia.
     */
    @Bean
    DefaultErrorHandler tratadorDeErro(KafkaTemplate<String, String> template,
                                       @Value("${app.kafka.retry.intervalo-inicial-ms:500}") long inicial,
                                       @Value("${app.kafka.retry.multiplicador:2.0}") double multiplicador,
                                       @Value("${app.kafka.retry.intervalo-maximo-ms:10000}") long maximo,
                                       @Value("${app.kafka.retry.tentativas:4}") int tentativas) {

        var backoff = new ExponentialBackOff(inicial, multiplicador);
        backoff.setMaxInterval(maximo);
        backoff.setMaxAttempts(tentativas);

        var recuperador = new DeadLetterPublishingRecoverer(template);
        var handler = new DefaultErrorHandler(recuperador, backoff);
        handler.setCommitRecovered(true);
        handler.setAckAfterHandle(true);
        return handler;
    }

    @Bean
    NewTopic topicoDlt(@Value("${app.kafka.topico-lancamentos}") String topico,
                       @Value("${app.kafka.replicas:1}") short replicas) {
        var nome = topico + "-dlt";
        log.info("topico de dead letter: {}", nome);
        return TopicBuilder.name(nome).partitions(1).replicas(replicas).build();
    }
}
