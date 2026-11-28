package br.com.leilaotcg.admin;

import br.com.leilaotcg.carta.CartaService;
import br.com.leilaotcg.comum.ApiException;
import br.com.leilaotcg.grafo.GrafoService;
import br.com.leilaotcg.grafo.TipoRelacao;
import br.com.leilaotcg.historico.HistoricoRepository;
import br.com.leilaotcg.historico.Registros.LanceHistorico;
import br.com.leilaotcg.historico.Registros.Venda;
import br.com.leilaotcg.leilao.LeilaoDtos.CriarLeilao;
import br.com.leilaotcg.leilao.LeilaoService;
import br.com.leilaotcg.leilao.PendenciasHistorico;
import com.mongodb.client.MongoClient;
import io.quarkus.redis.datasource.RedisDataSource;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.neo4j.driver.Driver;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

@Path("/admin")
@Tag(name = "Administração / demonstração")
public class AdminResource {

    private static final Map<String, Double> FATOR_CONDICAO =
            Map.of("M", 1.15, "NM", 1.0, "SP", 0.85, "MP", 0.7, "HP", 0.5, "D", 0.3);

    private final CartaService cartas;
    private final GrafoService grafo;
    private final HistoricoRepository historico;
    private final LeilaoService leiloes;
    private final PendenciasHistorico pendencias;
    private final RedisDataSource redis;
    private final MongoClient mongo;
    private final Driver neo4j;
    private final String mongoDb;
    private final boolean resetHabilitado;

    public AdminResource(CartaService cartas, GrafoService grafo, HistoricoRepository historico, LeilaoService leiloes,
                         PendenciasHistorico pendencias, RedisDataSource redis, MongoClient mongo, Driver neo4j,
                         @ConfigProperty(name = "quarkus.mongodb.database") String mongoDb,
                         @ConfigProperty(name = "app.admin.reset-habilitado", defaultValue = "false") boolean resetHabilitado) {
        this.cartas = cartas;
        this.grafo = grafo;
        this.historico = historico;
        this.leiloes = leiloes;
        this.pendencias = pendencias;
        this.redis = redis;
        this.mongo = mongo;
        this.neo4j = neo4j;
        this.mongoDb = mongoDb;
        this.resetHabilitado = resetHabilitado;
    }

    @GET
    @Path("/status")
    @Operation(summary = "Contagens básicas em cada banco")
    public Map<String, Object> status() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("cartas", cartas.contar());
        s.put("leiloes_ativos", leiloes.ativos(200).size());
        s.put("pendencias_historico", pendencias.tamanho());
        s.put("agora", leiloes.agora());
        return s;
    }

    @POST
    @Path("/seed")
    @Operation(summary = "Popula os 4 bancos com dados de exemplo (somente se não houver cartas)")
    public Map<String, Object> seed() {
        if (cartas.contar() > 0) throw new ApiException(409, "JA_POPULADO", "Já existem cartas cadastradas");
        Random rnd = new Random(42);
        List<DadosExemplo.Exemplo> exemplos = DadosExemplo.cartas();
        List<Long> ids = new ArrayList<>();
        for (DadosExemplo.Exemplo e : exemplos) ids.add(((Number) cartas.criar(e.carta()).get("id_carta")).longValue());
        for (double[] s : DadosExemplo.sinergias())
            grafo.relacionar(ids.get((int) s[0]), ids.get((int) s[1]), TipoRelacao.SINERGIA, s[2]);

        // Histórico dos últimos 12 meses: leilões antigos com IDs numa faixa própria.
        long leilaoId = 900_000;
        int vendas = 0, lances = 0;
        ZoneId fuso = HistoricoRepository.FUSO;
        LocalDate inicio = LocalDate.now(fuso).minusMonths(11).withDayOfMonth(1);
        for (int i = 0; i < exemplos.size(); i++) {
            DadosExemplo.Exemplo e = exemplos.get(i);
            Map<String, Object> c = e.carta();
            double base = e.precoBase() * FATOR_CONDICAO.getOrDefault((String) c.get("estado_carta"), 1.0);
            double tendencia = 0.6 + rnd.nextDouble() * 0.9; // preço final relativo ao inicial ao longo de 12 meses
            for (LocalDate dia = inicio; dia.isBefore(LocalDate.now(fuso)); dia = dia.plusDays(6 + rnd.nextInt(14))) {
                double progresso = ChronoUnit.DAYS.between(inicio, dia) / 365.0;
                double preco = base * (1 + (tendencia - 1) * progresso) * (0.88 + rnd.nextDouble() * 0.24);
                BigDecimal valorFinal = BigDecimal.valueOf(preco).setScale(2, RoundingMode.HALF_UP);
                Instant fim = dia.atTime(20 + rnd.nextInt(2), rnd.nextInt(60), rnd.nextInt(60)).atZone(fuso).toInstant();
                long id = ++leilaoId;
                long vendedor = 1001 + rnd.nextInt(5);
                int qtd = 3 + rnd.nextInt(8);
                BigDecimal incremento = BigDecimal.valueOf(Math.max(1, Math.round(preco * 0.03)));
                long lider = 0;
                for (int k = qtd; k >= 1; k--) {
                    BigDecimal v = valorFinal.subtract(incremento.multiply(BigDecimal.valueOf(qtd - k)));
                    if (v.signum() <= 0) continue;
                    long usuario = 2001 + rnd.nextInt(40);
                    if (k == qtd) lider = usuario;
                    historico.registrarLance(new LanceHistorico(id, fim.minusSeconds((qtd - k) * (5L + rnd.nextInt(50)) + 2),
                            k, usuario, v));
                    lances++;
                }
                historico.registrarVenda(new Venda(ids.get(i), id, vendedor, lider, fim, valorFinal,
                        (String) c.get("estado_carta"), (String) c.get("idioma")));
                vendas++;
            }
        }

        // Alguns leilões ativos para demonstrar o contexto 1.
        int[][] ativos = {{6, 1001, 180}, {12, 1002, 300}, {2, 1003, 600}, {15, 1004, 900}};
        for (int[] a : ativos) {
            double ref = exemplos.get(a[0]).precoBase();
            leiloes.criar(new CriarLeilao(ids.get(a[0]), (long) a[1],
                    BigDecimal.valueOf(Math.round(ref * 0.6)).setScale(2, RoundingMode.UNNECESSARY),
                    BigDecimal.valueOf(Math.max(1, Math.round(ref * 0.02))).setScale(2, RoundingMode.UNNECESSARY), a[2]));
        }
        return Map.of("cartas", ids.size(), "vendas_historicas", vendas, "lances_historicos", lances,
                "leiloes_ativos", ativos.length);
    }

    @DELETE
    @Path("/dados")
    @Operation(summary = "Apaga TODOS os dados dos 4 bancos (somente em dev)")
    public Map<String, Object> limpar() {
        if (!resetHabilitado) throw new ApiException(403, "PROIBIDO", "Reset desabilitado neste ambiente");
        redis.flushall();
        mongo.getDatabase(mongoDb).getCollection("cartas").deleteMany(new org.bson.Document());
        mongo.getDatabase(mongoDb).getCollection("contadores").deleteMany(new org.bson.Document());
        neo4j.executableQuery("MATCH (n:Carta) DETACH DELETE n").execute();
        historico.limpar();
        return Map.of("ok", true);
    }
}
