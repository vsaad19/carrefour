package br.com.fluxocaixa.consolidado.infrastructure.messaging;

import br.com.fluxocaixa.consolidado.application.ConsolidacaoService;
import br.com.fluxocaixa.consolidado.application.EventoLancamentoV1;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class LancamentoEventListener {

    private static final Logger log = LoggerFactory.getLogger(LancamentoEventListener.class);

    private final ConsolidacaoService consolidacao;
    private final ObjectMapper json;

    public LancamentoEventListener(ConsolidacaoService consolidacao, ObjectMapper json) {
        this.consolidacao = consolidacao;
        this.json = json;
    }

    /**
     * Unico ponto de entrada de dados vindos do ms-lancamentos.
     *
     * Uma excecao aqui faz a mensagem ser reentregue conforme o backoff e, esgotadas as
     * tentativas, ir para a DLT — nunca travando a particao indefinidamente.
     */
    @KafkaListener(
            topics = "${app.kafka.topico-lancamentos}",
            groupId = "${app.kafka.grupo-consumidor}",
            concurrency = "${app.kafka.concorrencia:3}")
    public void consumir(ConsumerRecord<String, String> registro) {
        var correlationId = cabecalho(registro, "outboxId");
        MDC.put("correlationId", correlationId);
        try {
            var evento = json.readValue(registro.value(), EventoLancamentoV1.class);
            var resultado = consolidacao.aplicar(evento);
            log.debug("evento consumido particao={} offset={} resultado={}",
                    registro.partition(), registro.offset(), resultado);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private String cabecalho(ConsumerRecord<String, String> registro, String nome) {
        var header = registro.headers().lastHeader(nome);
        return header == null ? registro.key() : new String(header.value());
    }
}
