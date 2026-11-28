package br.com.leilaotcg.historico;

import br.com.leilaotcg.historico.Registros.LanceHistorico;
import br.com.leilaotcg.historico.Registros.PrecoCarta;
import br.com.leilaotcg.historico.Registros.Venda;
import br.com.leilaotcg.historico.Registros.VendaVendedor;
import com.datastax.oss.driver.api.core.ConsistencyLevel;
import com.datastax.oss.driver.api.core.DefaultConsistencyLevel;
import com.datastax.oss.driver.api.core.cql.AsyncResultSet;
import com.datastax.oss.driver.api.core.cql.BatchStatement;
import com.datastax.oss.driver.api.core.cql.DefaultBatchType;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import com.datastax.oss.quarkus.runtime.api.session.QuarkusCqlSession;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * RD04/RD05 – Histórico no modelo Wide-Column (Cassandra). Modelagem query-first: cada tabela
 * atende exatamente uma consulta e já devolve as linhas ordenadas pela clustering key.
 * Escritas por QUORUM (RNF03), leitura de preços com consistência eventual (RNF06) e TTL de
 * 5 anos (RNF05). O particionamento por hash da partition key (Murmur3 + vnodes) é a forma de
 * consistent hashing do Cassandra (RNF04).
 */
@ApplicationScoped
public class HistoricoRepository {

    private static final Logger LOG = Logger.getLogger(HistoricoRepository.class);
    public static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final QuarkusCqlSession session;
    private final String ks;
    private final int rf;
    private final long ttl;
    private final ConsistencyLevel escrita;
    private final ConsistencyLevel leituraPrecos;

    private volatile Preparados p;

    private record Preparados(PreparedStatement inserirLance, PreparedStatement lances,
                              PreparedStatement inserirPreco, PreparedStatement precos,
                              PreparedStatement inserirVendaVendedor, PreparedStatement vendasVendedor) {}

    public HistoricoRepository(QuarkusCqlSession session,
                               @ConfigProperty(name = "historico.keyspace") String ks,
                               @ConfigProperty(name = "historico.replication-factor") int rf,
                               @ConfigProperty(name = "historico.ttl-segundos") long ttl,
                               @ConfigProperty(name = "historico.consistencia-escrita") String escrita,
                               @ConfigProperty(name = "historico.consistencia-leitura-precos") String leituraPrecos) {
        this.session = session;
        this.ks = ks;
        this.rf = rf;
        this.ttl = ttl;
        this.escrita = DefaultConsistencyLevel.valueOf(escrita);
        this.leituraPrecos = DefaultConsistencyLevel.valueOf(leituraPrecos);
    }

    void aoIniciar(@Observes StartupEvent ev) {
        try {
            preparados();
        } catch (RuntimeException e) {
            LOG.warn("Cassandra ainda indisponível; o schema será criado no primeiro uso: " + e.getMessage());
        }
    }

    private Preparados preparados() {
        Preparados atual = p;
        if (atual != null) return atual;
        synchronized (this) {
            if (p == null) {
                criarSchema();
                p = new Preparados(
                        session.prepare("INSERT INTO " + ks + ".lances_por_leilao (leilao_id, data_hora, lance_id, usuario_id, valor) VALUES (?, ?, ?, ?, ?)"),
                        session.prepare("SELECT leilao_id, data_hora, lance_id, usuario_id, valor FROM " + ks + ".lances_por_leilao WHERE leilao_id = ? LIMIT ?"),
                        session.prepare("INSERT INTO " + ks + ".precos_leiloados_por_carta (carta_id, ano_mes, data_venda, leilao_id, valor_final, condicao, idioma) VALUES (?, ?, ?, ?, ?, ?, ?)"),
                        session.prepare("SELECT carta_id, ano_mes, data_venda, leilao_id, valor_final, condicao, idioma FROM " + ks + ".precos_leiloados_por_carta WHERE carta_id = ? AND ano_mes = ? AND data_venda >= ?"),
                        session.prepare("INSERT INTO " + ks + ".vendas_por_vendedor (vendedor_id, ano_mes, data_venda, leilao_id, carta_id, valor_final) VALUES (?, ?, ?, ?, ?, ?)"),
                        session.prepare("SELECT vendedor_id, ano_mes, data_venda, leilao_id, carta_id, valor_final FROM " + ks + ".vendas_por_vendedor WHERE vendedor_id = ? AND ano_mes = ?"));
            }
            return p;
        }
    }

    private void criarSchema() {
        session.execute("CREATE KEYSPACE IF NOT EXISTS " + ks
                + " WITH replication = {'class': 'NetworkTopologyStrategy', 'dc1': " + rf + "}");
        // Append-only e imutável; leitura do leilão inteiro em ordem cronológica (RD04).
        session.execute("""
                CREATE TABLE IF NOT EXISTS %s.lances_por_leilao (
                    leilao_id  bigint,
                    data_hora  timestamp,
                    lance_id   int,
                    usuario_id bigint,
                    valor      decimal,
                    PRIMARY KEY ((leilao_id), data_hora, lance_id)
                ) WITH CLUSTERING ORDER BY (data_hora ASC, lance_id ASC)
                  AND default_time_to_live = %d
                  AND compaction = {'class': 'TimeWindowCompactionStrategy',
                                    'compaction_window_unit': 'DAYS', 'compaction_window_size': 30}
                """.formatted(ks, ttl));
        // Partição por carta + mês para limitar o tamanho da partição (RD05).
        session.execute("""
                CREATE TABLE IF NOT EXISTS %s.precos_leiloados_por_carta (
                    carta_id    bigint,
                    ano_mes     text,
                    data_venda  timestamp,
                    leilao_id   bigint,
                    valor_final decimal,
                    condicao    text,
                    idioma      text,
                    PRIMARY KEY ((carta_id, ano_mes), data_venda, leilao_id)
                ) WITH CLUSTERING ORDER BY (data_venda DESC, leilao_id ASC)
                  AND default_time_to_live = %d
                """.formatted(ks, ttl));
        session.execute("""
                CREATE TABLE IF NOT EXISTS %s.vendas_por_vendedor (
                    vendedor_id bigint,
                    ano_mes     text,
                    data_venda  timestamp,
                    leilao_id   bigint,
                    carta_id    bigint,
                    valor_final decimal,
                    PRIMARY KEY ((vendedor_id, ano_mes), data_venda, leilao_id)
                ) WITH CLUSTERING ORDER BY (data_venda DESC, leilao_id ASC)
                  AND default_time_to_live = %d
                """.formatted(ks, ttl));
        LOG.info("Schema do Cassandra pronto (keyspace " + ks + ", RF=" + rf + ")");
    }

    // ------------------------------------------------------------------ escrita

    public void registrarLance(LanceHistorico l) {
        session.execute(preparados().inserirLance
                .bind(l.leilaoId(), l.dataHora(), l.lanceId(), l.usuarioId(), l.valor())
                .setConsistencyLevel(escrita));
    }

    /** Grava a venda nas duas tabelas desnormalizadas em um batch LOGGED (ou grava as duas, ou nenhuma). */
    public void registrarVenda(Venda v) {
        Preparados ps = preparados();
        String anoMes = anoMes(v.dataVenda());
        BatchStatement batch = BatchStatement.builder(DefaultBatchType.LOGGED)
                .addStatement(ps.inserirPreco.bind(v.cartaId(), anoMes, v.dataVenda(), v.leilaoId(),
                        v.valorFinal(), v.condicao(), v.idioma()))
                .addStatement(ps.inserirVendaVendedor.bind(v.vendedorId(), anoMes, v.dataVenda(), v.leilaoId(),
                        v.cartaId(), v.valorFinal()))
                .setConsistencyLevel(escrita)
                .build();
        session.execute(batch);
    }

    /** Apenas para ambiente de demonstração. */
    public void limpar() {
        preparados();
        for (String t : List.of("lances_por_leilao", "precos_leiloados_por_carta", "vendas_por_vendedor"))
            session.execute("TRUNCATE " + ks + "." + t);
    }

    // ------------------------------------------------------------------ leitura

    public List<LanceHistorico> lances(long leilaoId, int limite) {
        List<LanceHistorico> out = new ArrayList<>();
        for (Row r : session.execute(preparados().lances.bind(leilaoId, Math.clamp(limite, 1, 10_000))
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM))) {
            out.add(new LanceHistorico(r.getLong("leilao_id"), r.getInstant("data_hora"), r.getInt("lance_id"),
                    r.getLong("usuario_id"), r.getBigDecimal("valor")));
        }
        return out;
    }

    /**
     * Preços das vendas de uma carta nos últimos N meses: uma consulta por partição (carta_id, ano_mes),
     * disparadas em paralelo e já ordenadas por data_venda DESC no disco.
     */
    public List<PrecoCarta> precos(long cartaId, int meses) {
        Preparados ps = preparados();
        Instant desde = YearMonth.now(FUSO).minusMonths(Math.clamp(meses, 1, 60) - 1L)
                .atDay(1).atStartOfDay(FUSO).toInstant();
        List<CompletableFuture<List<PrecoCarta>>> futuros = new ArrayList<>();
        for (String anoMes : mesesAte(meses)) {
            CompletionStage<AsyncResultSet> f = session.executeAsync(
                    ps.precos.bind(cartaId, anoMes, desde).setConsistencyLevel(leituraPrecos));
            futuros.add(f.thenCompose(rs -> coletar(rs, new ArrayList<>(), r -> new PrecoCarta(
                    r.getLong("carta_id"), r.getString("ano_mes"), r.getInstant("data_venda"), r.getLong("leilao_id"),
                    r.getBigDecimal("valor_final"), r.getString("condicao"), r.getString("idioma")))).toCompletableFuture());
        }
        List<PrecoCarta> out = new ArrayList<>();
        for (var f : futuros) out.addAll(f.join());
        out.sort(Comparator.comparing(PrecoCarta::dataVenda));
        return out;
    }

    public List<VendaVendedor> vendasVendedor(long vendedorId, int meses) {
        Preparados ps = preparados();
        List<CompletableFuture<List<VendaVendedor>>> futuros = new ArrayList<>();
        for (String anoMes : mesesAte(meses)) {
            futuros.add(session.executeAsync(ps.vendasVendedor.bind(vendedorId, anoMes).setConsistencyLevel(leituraPrecos))
                    .thenCompose(rs -> coletar(rs, new ArrayList<>(), r -> new VendaVendedor(
                            r.getLong("vendedor_id"), r.getString("ano_mes"), r.getInstant("data_venda"),
                            r.getLong("leilao_id"), r.getLong("carta_id"), r.getBigDecimal("valor_final"))))
                    .toCompletableFuture());
        }
        List<VendaVendedor> out = new ArrayList<>();
        for (var f : futuros) out.addAll(f.join()); // meses mais recentes primeiro, cada um já em ordem DESC
        return out;
    }

    private static <T> CompletionStage<List<T>> coletar(AsyncResultSet rs, List<T> acc,
                                                        java.util.function.Function<Row, T> map) {
        for (Row r : rs.currentPage()) acc.add(map.apply(r));
        if (rs.hasMorePages()) return rs.fetchNextPage().thenCompose(n -> coletar(n, acc, map));
        return CompletableFuture.completedFuture(acc);
    }

    /** Lista de partições ano_mes, do mês atual para trás. */
    static List<String> mesesAte(int meses) {
        YearMonth m = YearMonth.now(FUSO);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.clamp(meses, 1, 60); i++) out.add(m.minusMonths(i).toString());
        return out;
    }

    public static String anoMes(Instant instante) {
        return YearMonth.from(instante.atZone(FUSO)).toString();
    }
}
