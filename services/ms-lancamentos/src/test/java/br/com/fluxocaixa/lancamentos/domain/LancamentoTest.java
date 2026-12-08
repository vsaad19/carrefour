package br.com.fluxocaixa.lancamentos.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LancamentoTest {

    private static final UUID MERCHANT = UUID.randomUUID();
    private static final LocalDate HOJE = LocalDate.now();

    @Test
    @DisplayName("credito soma e debito subtrai no saldo")
    void sinalPorTipo() {
        var credito = novo(TipoLancamento.CREDITO, "100.00");
        var debito = novo(TipoLancamento.DEBITO, "30.00");

        assertThat(credito.valorComSinal()).isEqualByComparingTo("100.00");
        assertThat(debito.valorComSinal()).isEqualByComparingTo("-30.00");
    }

    @Test
    @DisplayName("valor zero ou negativo e rejeitado: o sentido vem do tipo, nunca do sinal")
    void valorDeveSerPositivo() {
        assertThatThrownBy(() -> novo(TipoLancamento.CREDITO, "0"))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("maior que zero");

        assertThatThrownBy(() -> novo(TipoLancamento.DEBITO, "-10.00"))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    @DisplayName("valor preserva 4 casas decimais sem arredondamento binario")
    void precisaoMonetaria() {
        var l = novo(TipoLancamento.CREDITO, "0.1235");
        assertThat(l.getValor()).isEqualByComparingTo(new BigDecimal("0.1235"));
        assertThat(l.getValor().scale()).isEqualTo(4);
    }

    @Test
    void moedaDeveSerIso4217() {
        assertThatThrownBy(() -> Lancamento.novo(MERCHANT, TipoLancamento.CREDITO, new BigDecimal("10"),
                "REAL", HOJE, null, null, "k", "teste"))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("ISO-4217");
    }

    @Test
    void dataFuturaERejeitada() {
        assertThatThrownBy(() -> Lancamento.novo(MERCHANT, TipoLancamento.CREDITO, new BigDecimal("10"),
                "BRL", HOJE.plusDays(5), null, null, "k", "teste"))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("futura");
    }

    @Test
    @DisplayName("estorno inverte o tipo e MANTEM a data de competencia original")
    void estornoMantemDataDeCompetencia() {
        var original = Lancamento.novo(MERCHANT, TipoLancamento.CREDITO, new BigDecimal("250.00"), "BRL",
                HOJE.minusDays(3), "venda", "VENDA", "chave-1", "operador");

        var estorno = original.estornar("supervisor");

        assertThat(estorno.getTipo()).isEqualTo(TipoLancamento.DEBITO);
        assertThat(estorno.getValor()).isEqualByComparingTo("250.00");
        assertThat(estorno.getDataCompetencia()).isEqualTo(original.getDataCompetencia());
        assertThat(estorno.getEstornoDe()).isEqualTo(original.getId());
        assertThat(estorno.ehEstorno()).isTrue();
        assertThat(original.ehEstorno()).isFalse();
    }

    @Test
    @DisplayName("estorno de estorno e bloqueado para nao criar cadeia infinita")
    void estornoDeEstornoERejeitado() {
        var original = novo(TipoLancamento.CREDITO, "10.00");
        var estorno = original.estornar("op");

        assertThatThrownBy(() -> estorno.estornar("op"))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    @DisplayName("credito seguido do seu estorno zera o efeito liquido no dia")
    void creditoMaisEstornoZeraOSaldo() {
        var original = novo(TipoLancamento.CREDITO, "99.99");
        var estorno = original.estornar("op");

        assertThat(original.valorComSinal().add(estorno.valorComSinal()))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    private Lancamento novo(TipoLancamento tipo, String valor) {
        return Lancamento.novo(MERCHANT, tipo, new BigDecimal(valor), "BRL", HOJE,
                "teste", "CATEGORIA", UUID.randomUUID().toString(), "teste");
    }
}
