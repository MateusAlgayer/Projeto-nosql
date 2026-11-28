package br.com.leilaotcg.comum;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DinheiroTest {

    @Test
    void convertePara_centavos() {
        assertEquals(35000, Dinheiro.centavos(new BigDecimal("350")));
        assertEquals(1, Dinheiro.centavos(new BigDecimal("0.01")));
    }

    @Test
    void rejeitaMaisDeDuasCasas() {
        assertThrows(ApiException.class, () -> Dinheiro.centavos(new BigDecimal("1.005")));
    }

    @Test
    void exigePositivo() {
        assertThrows(ApiException.class, () -> Dinheiro.exigirPositivo(BigDecimal.ZERO, "valor"));
        assertThrows(ApiException.class, () -> Dinheiro.exigirPositivo(null, "valor"));
    }
}
