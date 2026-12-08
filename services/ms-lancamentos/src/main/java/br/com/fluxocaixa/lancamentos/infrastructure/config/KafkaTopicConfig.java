package br.com.fluxocaixa.lancamentos.infrastructure.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    /**
     * Particionado por merchantId: garante ordem total dos lancamentos de um mesmo
     * comerciante, que e a unica ordem que o consolidado precisa.
     */
    @Bean
    NewTopic topicoLancamentos(@Value("${app.kafka.topico-lancamentos}") String nome,
                               @Value("${app.kafka.particoes:6}") int particoes,
                               @Value("${app.kafka.replicas:1}") short replicas) {
        return TopicBuilder.name(nome).partitions(particoes).replicas(replicas).build();
    }
}
