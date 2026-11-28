package br.com.leilaotcg.historico;

import java.math.BigDecimal;
import java.time.Instant;

/** Linhas das tabelas wide-column (uma tabela por consulta). */
public final class Registros {

    private Registros() {}

    /** lances_por_leilao: PK (leilao_id), clustering (data_hora, lance_id). */
    public record LanceHistorico(long leilaoId, Instant dataHora, int lanceId, long usuarioId, BigDecimal valor) {}

    /** Venda concluída, gravada de forma desnormalizada em precos_leiloados_por_carta e vendas_por_vendedor. */
    public record Venda(long cartaId, long leilaoId, long vendedorId, long compradorId, Instant dataVenda,
                        BigDecimal valorFinal, String condicao, String idioma) {}

    /** precos_leiloados_por_carta: PK (carta_id, ano_mes), clustering (data_venda DESC, leilao_id). */
    public record PrecoCarta(long cartaId, String anoMes, Instant dataVenda, long leilaoId,
                             BigDecimal valorFinal, String condicao, String idioma) {}

    /** vendas_por_vendedor: PK (vendedor_id, ano_mes), clustering (data_venda DESC, leilao_id). */
    public record VendaVendedor(long vendedorId, String anoMes, Instant dataVenda, long leilaoId,
                                long cartaId, BigDecimal valorFinal) {}
}
