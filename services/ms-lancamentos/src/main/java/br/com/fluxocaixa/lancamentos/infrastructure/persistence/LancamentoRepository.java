package br.com.fluxocaixa.lancamentos.infrastructure.persistence;

import br.com.fluxocaixa.lancamentos.domain.Lancamento;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface LancamentoRepository extends JpaRepository<Lancamento, UUID> {

    Optional<Lancamento> findByMerchantIdAndIdempotencyKey(UUID merchantId, String idempotencyKey);

    Optional<Lancamento> findByIdAndMerchantId(UUID id, UUID merchantId);

    boolean existsByMerchantIdAndEstornoDe(UUID merchantId, UUID estornoDe);

    @Query("""
            select l from Lancamento l
            where l.merchantId = :merchantId
              and l.dataCompetencia between :inicio and :fim
            order by l.dataCompetencia desc, l.criadoEm desc
            """)
    Page<Lancamento> buscarPorPeriodo(@Param("merchantId") UUID merchantId,
                                      @Param("inicio") LocalDate inicio,
                                      @Param("fim") LocalDate fim,
                                      Pageable pageable);

    @Query("""
            select l from Lancamento l
            where l.dataCompetencia between :inicio and :fim
              and (:merchantId is null or l.merchantId = :merchantId)
            order by l.criadoEm asc
            """)
    Page<Lancamento> buscarParaReprocessamento(@Param("merchantId") UUID merchantId,
                                               @Param("inicio") LocalDate inicio,
                                               @Param("fim") LocalDate fim,
                                               Pageable pageable);
}
