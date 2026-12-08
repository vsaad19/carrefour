package br.com.fluxocaixa.lancamentos.infrastructure.persistence;

import br.com.fluxocaixa.lancamentos.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * FOR UPDATE SKIP LOCKED permite varias replicas do relay rodando em paralelo
     * sem que uma bloqueie a outra e sem publicar o mesmo evento duas vezes.
     */
    @Query(value = """
            select * from outbox_event
            where publicado_em is null
            order by ocorrido_em
            limit :limite
            for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> buscarPendentes(@Param("limite") int limite);

    long countByPublicadoEmIsNull();
}
