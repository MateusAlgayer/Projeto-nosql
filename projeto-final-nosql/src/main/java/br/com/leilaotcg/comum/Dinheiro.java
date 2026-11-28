package br.com.leilaotcg.comum;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Conversões de valores monetários (sempre 2 casas decimais). */
public final class Dinheiro {

    private Dinheiro() {}

    public static BigDecimal of(String valor) {
        return valor == null || valor.isBlank() ? null : new BigDecimal(valor).setScale(2, RoundingMode.UNNECESSARY);
    }

    public static long centavos(BigDecimal valor) {
        try {
            return valor.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw ApiException.invalido("Valores monetários aceitam no máximo 2 casas decimais");
        }
    }

    public static String texto(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    public static void exigirPositivo(BigDecimal valor, String campo) {
        if (valor == null || valor.signum() <= 0) {
            throw ApiException.invalido("'" + campo + "' deve ser maior que zero");
        }
        centavos(valor);
    }
}
