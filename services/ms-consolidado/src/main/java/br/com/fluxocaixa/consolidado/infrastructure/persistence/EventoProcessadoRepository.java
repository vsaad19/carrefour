package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import br.com.fluxocaixa.consolidado.domain.EventoProcessado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface EventoProcessadoRepository extends JpaRepository<EventoProcessado, UUID> {

    /**
     * Retorna 1 quando o evento e novo e 0 quando ja havia sido processado.
     * O "on conflict do nothing" resolve a corrida entre consumidores concorrentes
     * sem lock explicito e sem transacao serializavel.
     */
    @Modifying
    @Query(value = """
            insert into evento_processado (event_id, lancamento_id, processado_em)
            values (:eventId, :lancamentoId, :momento)
            on conflict (event_id) do nothing
            """, nativeQuery = true)
    int registrarSeNovo(@Param("eventId") UUID eventId,
                        @Param("lancamentoId") UUID lancamentoId,
                        @Param("momento") Instant momento);

    @Modifying
    @Query(value = "delete from evento_processado where processado_em < :limite", nativeQuery = true)
    int expurgarAnterioresA(@Param("limite") Instant limite);
}
