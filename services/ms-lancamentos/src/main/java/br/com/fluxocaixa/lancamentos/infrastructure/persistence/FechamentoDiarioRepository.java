package br.com.fluxocaixa.lancamentos.infrastructure.persistence;

import br.com.fluxocaixa.lancamentos.domain.FechamentoDiario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.UUID;

public interface FechamentoDiarioRepository extends JpaRepository<FechamentoDiario, FechamentoDiario.Chave> {

    boolean existsByMerchantIdAndDataCompetencia(UUID merchantId, LocalDate dataCompetencia);
}
