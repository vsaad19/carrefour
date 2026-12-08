package br.com.fluxocaixa.lancamentos.application;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import br.com.fluxocaixa.lancamentos.domain.OutboxEvent;
import br.com.fluxocaixa.lancamentos.infrastructure.persistence.OutboxEventRepository;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class PublicadorDeEventos {

    private final OutboxEventRepository outbox;
    private final ObjectMapper json;

    public PublicadorDeEventos(OutboxEventRepository outbox, ObjectMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    /**
     * Grava o evento na outbox. Participa da transacao do chamador por construcao:
     * nenhum broker e tocado aqui.
     */
    public void enfileirar(Lancamento lancamento, String tipoEvento) {
        var evento = EventoLancamentoV1.de(lancamento, tipoEvento);
        outbox.save(new OutboxEvent(
                lancamento.getId(),
                "Lancamento",
                tipoEvento,
                lancamento.getMerchantId().toString(),
                serializar(evento)));
    }

    private String serializar(EventoLancamentoV1 evento) {
        try {
            return json.writeValueAsString(evento);
        } catch (JacksonException e) {
            throw new IllegalStateException("Falha ao serializar evento de lancamento", e);
        }
    }
}
