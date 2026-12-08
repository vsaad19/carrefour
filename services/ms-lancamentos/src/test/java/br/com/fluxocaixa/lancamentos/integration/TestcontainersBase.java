package br.com.fluxocaixa.lancamentos.integration;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Postgres e Kafka reais, no padrao singleton.
 *
 * Os containers sao iniciados uma vez por JVM e deliberadamente NAO sao parados entre
 * classes de teste: o contexto Spring e cacheado e reutilizado, e containers reiniciados
 * invalidariam a conexao desse contexto. O Ryuk do Testcontainers remove tudo no fim.
 *
 * H2 e broker em memoria esconderiam exatamente o que precisa ser verificado aqui:
 * o comportamento das constraints de idempotencia e a entrega at-least-once do broker.
 */
public abstract class TestcontainersBase {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:4.2.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }
}
