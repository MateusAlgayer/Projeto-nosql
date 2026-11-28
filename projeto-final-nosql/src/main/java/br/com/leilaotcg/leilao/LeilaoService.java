package br.com.leilaotcg.leilao;

import br.com.leilaotcg.carta.CartaService;
import br.com.leilaotcg.comum.ApiException;
import br.com.leilaotcg.comum.Dinheiro;
import br.com.leilaotcg.historico.HistoricoRepository;
import br.com.leilaotcg.historico.Registros.LanceHistorico;
import br.com.leilaotcg.historico.Registros.Venda;
import br.com.leilaotcg.leilao.LeilaoDtos.CartaEmAlta;
import br.com.leilaotcg.leilao.LeilaoDtos.CriarLeilao;
import br.com.leilaotcg.leilao.LeilaoDtos.DarLance;
import br.com.leilaotcg.leilao.LeilaoDtos.EstadoLeilao;
import br.com.leilaotcg.leilao.LeilaoDtos.LanceAceito;
import br.com.leilaotcg.leilao.LeilaoDtos.PosicaoRanking;
import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.hash.HashCommands;
import io.quarkus.redis.datasource.keys.KeyCommands;
import io.quarkus.redis.datasource.sortedset.ScoreRange;
import io.quarkus.redis.datasource.sortedset.ScoredValue;
import io.quarkus.redis.datasource.sortedset.SortedSetCommands;
import io.quarkus.redis.datasource.sortedset.ZAddArgs;
import io.quarkus.redis.datasource.sortedset.ZRangeArgs;
import io.quarkus.redis.datasource.value.ValueCommands;
import io.vertx.redis.client.Response;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Contexto 1 – leilão ativo no modelo Chave-Valor (Redis).
 * <ul>
 *   <li>{@code leilao:{id}:estado} – hash com o estado (RD01, leitura parcial via HMGET);</li>
 *   <li>{@code leilao:{id}:ranking} – sorted set valor → lance (RD03, ordenação mantida na escrita);</li>
 *   <li>{@code leilao:{id}:lances} – hash com os dados de cada lance (quem deu, quando).</li>
 * </ul>
 * O lance (RD02) é um script Lua: ler, validar e gravar acontecem atomicamente no nó líder do slot.
 */
@ApplicationScoped
public class LeilaoService {

    private static final Logger LOG = Logger.getLogger(LeilaoService.class);
    private static final String[] CAMPOS_ESTADO = {"status", "carta_id", "carta_nome", "condicao", "idioma",
            "vendedor_id", "lance_inicial", "maior_lance", "lider_id", "incremento", "qtd_lances",
            "criado_em", "encerra_em", "encerrado_em"};

    private final RedisDataSource redis;
    private final RedisScripts scripts;
    private final HashCommands<String, String, String> hash;
    private final SortedSetCommands<String, String> zset;
    private final ValueCommands<String, Long> contador;
    private final KeyCommands<String> chaves;
    private final CartaService cartas;
    private final HistoricoRepository historico;
    private final PendenciasHistorico pendencias;
    private final long extensaoMs;
    private final long ttlEncerrado;

    public LeilaoService(RedisDataSource redis, RedisScripts scripts, CartaService cartas,
                         HistoricoRepository historico, PendenciasHistorico pendencias,
                         @ConfigProperty(name = "leilao.extensao-por-lance-ms") long extensaoMs,
                         @ConfigProperty(name = "leilao.ttl-encerrado-segundos") long ttlEncerrado) {
        this.redis = redis;
        this.scripts = scripts;
        this.hash = redis.hash(String.class, String.class, String.class);
        this.zset = redis.sortedSet(String.class, String.class);
        this.contador = redis.value(String.class, Long.class);
        this.chaves = redis.key();
        this.cartas = cartas;
        this.historico = historico;
        this.pendencias = pendencias;
        this.extensaoMs = extensaoMs;
        this.ttlEncerrado = ttlEncerrado;
    }

    /** Relógio do Redis: mesma fonte de tempo usada pelos scripts de lance e encerramento. */
    public long agora() {
        Response t = redis.execute("TIME");
        return t.get(0).toLong() * 1000 + t.get(1).toLong() / 1000;
    }

    // ------------------------------------------------------------------ criação

    public EstadoLeilao criar(CriarLeilao req) {
        if (req == null || req.cartaId() == null || req.vendedorId() == null)
            throw ApiException.invalido("'carta_id' e 'vendedor_id' são obrigatórios");
        Dinheiro.exigirPositivo(req.lanceInicial(), "lance_inicial");
        Dinheiro.exigirPositivo(req.incremento(), "incremento");
        int duracao = req.duracaoSegundos() == null ? 300 : req.duracaoSegundos();
        if (duracao < 10 || duracao > 7 * 24 * 3600)
            throw ApiException.invalido("'duracao_segundos' deve estar entre 10 s e 7 dias");
        Map<String, Object> carta = cartas.buscar(req.cartaId());

        long id = contador.incr(LeilaoChaves.SEQ_LEILAO);
        long agora = agora();
        long encerraEm = agora + duracao * 1000L;
        Map<String, String> estado = new LinkedHashMap<>();
        estado.put("status", "ATIVO");
        estado.put("carta_id", String.valueOf(req.cartaId()));
        estado.put("carta_nome", String.valueOf(carta.get("nome_carta")));
        estado.put("condicao", String.valueOf(carta.get("estado_carta")));
        estado.put("idioma", String.valueOf(carta.get("idioma")));
        estado.put("vendedor_id", String.valueOf(req.vendedorId()));
        estado.put("lance_inicial", Dinheiro.texto(req.lanceInicial()));
        estado.put("maior_lance", "0.00");
        estado.put("lider_id", "");
        estado.put("incremento", Dinheiro.texto(req.incremento()));
        estado.put("qtd_lances", "0");
        estado.put("criado_em", String.valueOf(agora));
        estado.put("encerra_em", String.valueOf(encerraEm));
        hash.hset(LeilaoChaves.estado(id), estado);
        zset.zadd(LeilaoChaves.ATIVOS, encerraEm, String.valueOf(id));
        return estado(id);
    }

    // ------------------------------------------------------------------ RD01

    public EstadoLeilao estado(long id) {
        Map<String, String> h = hash.hmget(LeilaoChaves.estado(id), CAMPOS_ESTADO);
        if (h == null || h.get("status") == null) throw ApiException.naoEncontrado("Leilão " + id + " não encontrado");
        return paraEstado(id, h, agora());
    }

    public List<EstadoLeilao> ativos(int limite) {
        List<String> ids = zset.zrange(LeilaoChaves.ATIVOS, 0, Math.clamp(limite, 1, 200) - 1L);
        return carregar(ids);
    }

    public List<EstadoLeilao> encerrados(int limite) {
        List<String> ids = zset.zrange(LeilaoChaves.ENCERRADOS, 0, Math.clamp(limite, 1, 200) - 1L, new ZRangeArgs().rev());
        return carregar(ids);
    }

    private List<EstadoLeilao> carregar(List<String> ids) {
        long agora = agora();
        List<EstadoLeilao> out = new ArrayList<>();
        for (String id : ids) {
            Map<String, String> h = hash.hmget(LeilaoChaves.estado(Long.parseLong(id)), CAMPOS_ESTADO);
            if (h != null && h.get("status") != null) out.add(paraEstado(Long.parseLong(id), h, agora));
        }
        return out;
    }

    // ------------------------------------------------------------------ RD02

    public LanceAceito darLance(long id, DarLance req) {
        if (req == null || req.usuarioId() == null) throw ApiException.invalido("'usuario_id' é obrigatório");
        Dinheiro.exigirPositivo(req.valor(), "valor");
        List<String> r = scripts.executar(RedisScripts.DAR_LANCE,
                List.of(LeilaoChaves.estado(id), LeilaoChaves.ranking(id), LeilaoChaves.lances(id)),
                String.valueOf(req.usuarioId()), String.valueOf(Dinheiro.centavos(req.valor())), String.valueOf(extensaoMs));
        if (!"OK".equals(r.getFirst())) throw rejeicao(r);

        String lanceId = r.get(1);
        BigDecimal valor = new BigDecimal(r.get(2));
        long encerraEm = Long.parseLong(r.get(3));
        long dataHora = Long.parseLong(r.get(4));

        // 1º) RD04: append no histórico (QUORUM). Se falhar, vai para o outbox e é reprocessado (RNF03).
        LanceHistorico registro = new LanceHistorico(id, Instant.ofEpochMilli(dataHora),
                Integer.parseInt(lanceId.substring("lance:".length())), req.usuarioId(), valor);
        boolean persistido = true;
        try {
            historico.registrarLance(registro);
        } catch (RuntimeException e) {
            persistido = false;
            LOG.warn("Falha ao gravar lance no Cassandra, enviado ao outbox: " + e.getMessage());
            try {
                pendencias.adicionarLance(registro);
            } catch (RuntimeException e2) {
                LOG.errorf(e2, "LANCE NÃO PERSISTIDO NO HISTÓRICO: %s", registro);
            }
        }

        // 2º) Índices globais: ficam fora do script porque vivem em outros slots do cluster.
        // São best-effort: se o índice de ativos ficar defasado, o job de encerramento relê o
        // encerra_em verdadeiro do hash e corrige o score (resultado NAO_EXPIRADO).
        try {
            // XX: só atualiza se o leilão ainda estiver no índice (não reinsere um leilão já encerrado).
            zset.zadd(LeilaoChaves.ATIVOS, new ZAddArgs().xx(), encerraEm, String.valueOf(id));
            String chaveAlta = LeilaoChaves.emAlta(LeilaoChaves.hoje());
            zset.zincrby(chaveAlta, 1, r.get(7));
            chaves.expire(chaveAlta, 2 * 24 * 3600);
        } catch (RuntimeException e) {
            LOG.warn("Falha ao atualizar índices do leilão " + id + ": " + e.getMessage());
        }
        return new LanceAceito(id, lanceId, req.usuarioId(), valor, dataHora, encerraEm,
                new BigDecimal(r.get(5)), Integer.parseInt(r.get(6)), persistido);
    }

    private static ApiException rejeicao(List<String> r) {
        String codigo = r.get(1);
        return switch (codigo) {
            case "LEILAO_INEXISTENTE" -> ApiException.naoEncontrado("Leilão não encontrado");
            case "LEILAO_ENCERRADO" -> new ApiException(409, codigo, "O leilão já foi encerrado");
            case "VENDEDOR_NAO_PODE_DAR_LANCE" -> new ApiException(409, codigo, "O vendedor não pode dar lances no próprio leilão");
            case "USUARIO_JA_LIDERA" -> new ApiException(409, codigo, "Você já é o líder deste leilão");
            case "LANCE_ABAIXO_DO_MINIMO" -> new ApiException(409, codigo, "O lance mínimo agora é " + r.get(2),
                    Map.of("lance_minimo", new BigDecimal(r.get(2))));
            default -> new ApiException(409, codigo, "Lance rejeitado");
        };
    }

    // ------------------------------------------------------------------ RD03

    public List<PosicaoRanking> ranking(long id, int n) {
        if (!chaves.exists(LeilaoChaves.estado(id))) throw ApiException.naoEncontrado("Leilão " + id + " não encontrado");
        List<ScoredValue<String>> top = zset.zrangeWithScores(LeilaoChaves.ranking(id), 0, Math.clamp(n, 1, 100) - 1L,
                new ZRangeArgs().rev());
        if (top.isEmpty()) return List.of();
        String[] membros = top.stream().map(ScoredValue::value).toArray(String[]::new);
        Map<String, String> detalhes = hash.hmget(LeilaoChaves.lances(id), membros);
        List<PosicaoRanking> out = new ArrayList<>();
        int pos = 1;
        for (ScoredValue<String> sv : top) {
            String[] d = detalhes.getOrDefault(sv.value(), "0|0|0").split("\\|");
            out.add(new PosicaoRanking(pos++, sv.value(), Long.parseLong(d[0]),
                    BigDecimal.valueOf(sv.score()).setScale(2, java.math.RoundingMode.HALF_UP), Long.parseLong(d[2])));
        }
        return out;
    }

    // ------------------------------------------------------------------ cartas em alta

    public List<CartaEmAlta> emAlta(int limite) {
        List<ScoredValue<String>> top = zset.zrangeWithScores(LeilaoChaves.emAlta(LeilaoChaves.hoje()), 0,
                Math.clamp(limite, 1, 50) - 1L, new ZRangeArgs().rev());
        Map<Long, Map<String, Object>> info = cartas.buscarVarias(top.stream().map(s -> Long.parseLong(s.value())).toList());
        List<CartaEmAlta> out = new ArrayList<>();
        for (ScoredValue<String> sv : top) {
            Map<String, Object> c = info.getOrDefault(Long.parseLong(sv.value()), Map.of());
            out.add(new CartaEmAlta(Long.parseLong(sv.value()), (String) c.get("nome_carta"),
                    (String) c.get("modelo_carta"), (long) sv.score()));
        }
        return out;
    }

    // ------------------------------------------------------------------ encerramento

    /** IDs de leilões cujo cronômetro (segundo o índice) já zerou. */
    public List<String> candidatosAEncerrar(int limite) {
        return zset.zrangebyscore(LeilaoChaves.ATIVOS, new ScoreRange<>(Double.NEGATIVE_INFINITY, (double) agora()),
                new ZRangeArgs().limit(0, limite));
    }

    /**
     * Tenta encerrar o leilão. O script garante que só um processo encerra e só depois do fim real
     * do cronômetro (que pode ter sido estendido por um lance após a leitura do índice).
     */
    public void encerrar(long id) {
        List<String> r = scripts.executar(RedisScripts.ENCERRAR, List.of(LeilaoChaves.estado(id)));
        String resultado = r.getFirst();
        switch (resultado) {
            case "NAO_EXPIRADO" -> zset.zadd(LeilaoChaves.ATIVOS, new ZAddArgs().xx(), Double.parseDouble(r.get(1)), String.valueOf(id));
            case "INEXISTENTE", "JA_ENCERRADO" -> zset.zrem(LeilaoChaves.ATIVOS, String.valueOf(id));
            default -> finalizar(id, resultado, Long.parseLong(r.get(1)));
        }
    }

    private void finalizar(long id, String status, long encerradoEm) {
        zset.zrem(LeilaoChaves.ATIVOS, String.valueOf(id));
        zset.zadd(LeilaoChaves.ENCERRADOS, encerradoEm, String.valueOf(id));
        zset.zremrangebyrank(LeilaoChaves.ENCERRADOS, 0, -201); // mantém só os 200 mais recentes
        for (String k : List.of(LeilaoChaves.estado(id), LeilaoChaves.ranking(id), LeilaoChaves.lances(id)))
            chaves.expire(k, ttlEncerrado);
        LOG.infof("Leilão %d encerrado: %s", id, status);
        if (!"VENDIDO".equals(status)) return;

        Map<String, String> h = hash.hmget(LeilaoChaves.estado(id), CAMPOS_ESTADO);
        Venda venda = new Venda(Long.parseLong(h.get("carta_id")), id, Long.parseLong(h.get("vendedor_id")),
                Long.parseLong(h.get("lider_id")), Instant.ofEpochMilli(encerradoEm), new BigDecimal(h.get("maior_lance")),
                h.get("condicao"), h.get("idioma"));
        try {
            historico.registrarVenda(venda);
        } catch (RuntimeException e) {
            LOG.warn("Falha ao gravar venda no Cassandra, enviada ao outbox: " + e.getMessage());
            pendencias.adicionarVenda(venda);
        }
    }

    // ------------------------------------------------------------------ util

    private EstadoLeilao paraEstado(long id, Map<String, String> h, long agora) {
        int qtd = Integer.parseInt(h.getOrDefault("qtd_lances", "0"));
        BigDecimal maior = Dinheiro.of(h.get("maior_lance"));
        BigDecimal incremento = Dinheiro.of(h.get("incremento"));
        BigDecimal inicial = Dinheiro.of(h.get("lance_inicial"));
        long encerraEm = Long.parseLong(h.get("encerra_em"));
        boolean ativo = "ATIVO".equals(h.get("status"));
        return new EstadoLeilao(id, h.get("status"), longo(h.get("carta_id")), h.get("carta_nome"), h.get("condicao"),
                h.get("idioma"), longo(h.get("vendedor_id")), inicial, qtd == 0 ? null : maior, longo(h.get("lider_id")),
                incremento, qtd, ativo ? (qtd == 0 ? inicial : maior.add(incremento)) : null,
                longo(h.get("criado_em")), encerraEm, longo(h.get("encerrado_em")),
                ativo ? Math.max(0, encerraEm - agora) : 0, agora);
    }

    private static Long longo(String s) {
        return s == null || s.isBlank() ? null : Long.valueOf(s);
    }

}
