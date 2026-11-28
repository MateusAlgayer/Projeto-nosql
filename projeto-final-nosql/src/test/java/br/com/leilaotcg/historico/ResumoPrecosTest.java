package br.com.leilaotcg.historico;

import br.com.leilaotcg.historico.Registros.PrecoCarta;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResumoPrecosTest {

    private static PrecoCarta venda(long segundos, String valor) {
        return new PrecoCarta(1, "2026-09", Instant.ofEpochSecond(segundos), segundos, new BigDecimal(valor), "NM", "PT");
    }

    @Test
    void calculaEstatisticas() {
        var r = HistoricoResource.resumir(List.of(venda(1, "280.00"), venda(2, "310.00"), venda(3, "350.00"), venda(4, "300.00")));
        assertEquals(4, r.vendas());
        assertEquals(new BigDecimal("280.00"), r.minimo());
        assertEquals(new BigDecimal("350.00"), r.maximo());
        assertEquals(new BigDecimal("310.00"), r.media());
        assertEquals(new BigDecimal("305.00"), r.mediana());
        assertEquals(new BigDecimal("300.00"), r.ultimo(), "último = venda mais recente, não o maior");
    }

    @Test
    void semVendas() {
        var r = HistoricoResource.resumir(List.of());
        assertEquals(0, r.vendas());
        assertNull(r.media());
    }

    @Test
    void particoesDeMesesSaoConsecutivas() {
        List<String> meses = HistoricoRepository.mesesAte(12);
        assertEquals(12, meses.size());
        assertEquals(java.time.YearMonth.now(HistoricoRepository.FUSO).toString(), meses.getFirst());
    }
}
