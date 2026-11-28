package br.com.leilaotcg.leilao;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Convenção de chaves do modelo Chave-Valor.
 * As chaves de um mesmo leilão usam a hash tag {id}: no Redis Cluster todas caem no mesmo slot
 * (mesmo nó líder), o que permite o script de lance atômico e serializado por leilão (RD02, RNF02),
 * enquanto leilões diferentes se espalham pelo cluster via hash (RNF04).
 */
public final class LeilaoChaves {

    private LeilaoChaves() {}

    public static final String SEQ_LEILAO = "seq:leilao";
    /** Índice de leilões ativos: score = encerra_em (epoch ms). Usado na listagem e no encerramento. */
    public static final String ATIVOS = "leiloes:ativos";
    /** Últimos leilões encerrados: score = encerrado_em (epoch ms). */
    public static final String ENCERRADOS = "leiloes:encerrados";
    /** Outbox de escritas no histórico que falharam e serão reprocessadas (RNF03). */
    public static final String PENDENCIAS_HISTORICO = "pendencias:historico";

    public static String estado(long leilaoId) { return "leilao:{" + leilaoId + "}:estado"; }
    public static String ranking(long leilaoId) { return "leilao:{" + leilaoId + "}:ranking"; }
    public static String lances(long leilaoId) { return "leilao:{" + leilaoId + "}:lances"; }

    /** Trending diário de cartas: sorted set com o número de lances por carta no dia. */
    public static String emAlta(LocalDate dia) { return "cartas:em_alta:" + dia; }

    public static LocalDate hoje() { return LocalDate.now(ZoneId.of("America/Sao_Paulo")); }
}
