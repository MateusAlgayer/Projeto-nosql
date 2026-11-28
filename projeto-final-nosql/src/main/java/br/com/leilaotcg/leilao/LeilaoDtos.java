package br.com.leilaotcg.leilao;

import java.math.BigDecimal;
import java.util.List;

public final class LeilaoDtos {

    private LeilaoDtos() {}

    public record CriarLeilao(Long cartaId, Long vendedorId, BigDecimal lanceInicial, BigDecimal incremento,
                              Integer duracaoSegundos) {}

    public record DarLance(Long usuarioId, BigDecimal valor) {}

    /** RD01 – estado do leilão (leitura parcial do hash) + campos derivados para a interface. */
    public record EstadoLeilao(long leilaoId, String status, Long cartaId, String cartaNome, String condicao,
                               String idioma, Long vendedorId, BigDecimal lanceInicial, BigDecimal maiorLance,
                               Long liderId, BigDecimal incremento, int qtdLances, BigDecimal lanceMinimo,
                               Long criadoEm, Long encerraEm, Long encerradoEm, long restanteMs, long agora) {}

    public record LanceAceito(long leilaoId, String lanceId, long usuarioId, BigDecimal valor, long dataHora,
                              long encerraEm, BigDecimal proximoLanceMinimo, int qtdLances,
                              boolean persistidoNoHistorico) {}

    /** RD03 – posição do ranking (Sorted Set). */
    public record PosicaoRanking(int posicao, String lanceId, long usuarioId, BigDecimal valor, Long dataHora) {}

    public record CartaEmAlta(long cartaId, String nome, String modeloCarta, long lancesHoje) {}

    public record Pagina<T>(List<T> itens, long total) {}
}
