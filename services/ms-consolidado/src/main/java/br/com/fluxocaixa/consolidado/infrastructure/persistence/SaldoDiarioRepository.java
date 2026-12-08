package br.com.fluxocaixa.consolidado.infrastructure.persistence;

import br.com.fluxocaixa.consolidado.domain.SaldoDiario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SaldoDiarioRepository extends JpaRepository<SaldoDiario, SaldoDiario.Chave> {

    Optional<SaldoDiario> findByMerchantIdAndDataCompetencia(UUID merchantId, LocalDate data);

    List<SaldoDiario> findByMerchantIdAndDataCompetenciaBetweenOrderByDataCompetencia(
            UUID merchantId, LocalDate inicio, LocalDate fim);

    /**
     * Upsert atomico: a agregacao acontece dentro do banco, numa unica instrucao.
     *
     * Alternativa descartada: ler, somar em memoria e gravar. Isso exigiria lock otimista
     * com retry e serializaria o processamento de um mesmo dia; aqui varias particoes
     * podem aplicar eventos do mesmo merchant sem conflito logico.
     */
    @Modifying
    @Query(value = """
            insert into saldo_diario (merchant_id, data_competencia, total_creditos, total_debitos,
                                      saldo, qtd_lancamentos, moeda, atualizado_em)
            values (:merchantId, :data, :credito, :debito, :delta, 1, :moeda, :momento)
            on conflict (merchant_id, data_competencia) do update set
                total_creditos  = saldo_diario.total_creditos + excluded.total_creditos,
                total_debitos   = saldo_diario.total_debitos  + excluded.total_debitos,
                saldo           = saldo_diario.saldo          + excluded.saldo,
                qtd_lancamentos = saldo_diario.qtd_lancamentos + 1,
                atualizado_em   = greatest(saldo_diario.atualizado_em, excluded.atualizado_em)
            """, nativeQuery = true)
    void aplicar(@Param("merchantId") UUID merchantId,
                 @Param("data") LocalDate data,
                 @Param("credito") BigDecimal credito,
                 @Param("debito") BigDecimal debito,
                 @Param("delta") BigDecimal delta,
                 @Param("moeda") String moeda,
                 @Param("momento") java.time.Instant momento);

    @Modifying
    @Query(value = """
            delete from saldo_diario
            where data_competencia between :inicio and :fim
              and (:merchantId is null or merchant_id = :merchantId)
            """, nativeQuery = true)
    int limparPeriodo(@Param("merchantId") UUID merchantId,
                      @Param("inicio") LocalDate inicio,
                      @Param("fim") LocalDate fim);
}
