package br.com.fluxocaixa.consolidado.application;

import br.com.fluxocaixa.consolidado.infrastructure.persistence.SaldoDiarioRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Caminho de leitura dimensionado para o pico de 50 req/s.
 *
 * O cache absorve a maior parte do trafego — a mesma data e relida varias vezes ao longo
 * do dia — e o @ConcurrencyLimit age como bulkhead: sob avalanche o excedente e rejeitado
 * rapido, em vez de esgotar o pool de conexoes e derrubar o servico inteiro.
 */
@Service
public class ConsultaConsolidadoService {

    private final SaldoDiarioRepository saldos;

    public ConsultaConsolidadoService(SaldoDiarioRepository saldos) {
        this.saldos = saldos;
    }

    @Cacheable(value = "saldo-diario", key = "#merchantId.toString() + ':' + #data.toString()")
    @ConcurrencyLimit(50)
    @Transactional(readOnly = true)
    public SaldoDiarioView doDia(UUID merchantId, LocalDate data) {
        return saldos.findByMerchantIdAndDataCompetencia(merchantId, data)
                .map(SaldoDiarioView::de)
                .orElseGet(() -> SaldoDiarioView.vazio(merchantId, data));
    }

    @ConcurrencyLimit(25)
    @Transactional(readOnly = true)
    public List<SaldoDiarioView> doPeriodo(UUID merchantId, LocalDate inicio, LocalDate fim) {
        return saldos.findByMerchantIdAndDataCompetenciaBetweenOrderByDataCompetencia(merchantId, inicio, fim)
                .stream().map(SaldoDiarioView::de).toList();
    }
}
