package br.com.leilaotcg.grafo;

import br.com.leilaotcg.comum.ApiException;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jboss.logging.Logger;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.neo4j.driver.Value;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RD07 – Recomendação de cartas em um grafo de arestas ponderadas (Neo4j).
 * Nó: (:Carta {id, nome, modelo}); arestas: [:SIMILAR {peso, origem}] e [:SINERGIA {peso, origem}],
 * com peso em (0, 1]. O score de uma recomendação a k graus de distância é o produto dos pesos do
 * melhor caminho, então relações indiretas contam, mas valem menos que as diretas.
 */
@ApplicationScoped
public class GrafoService {

    private static final Logger LOG = Logger.getLogger(GrafoService.class);

    public record Recomendacao(long cartaId, String nome, String modelo, double score, int grau, List<String> caminho) {}
    public record Relacao(long cartaId, String nome, String modelo, String tipo, double peso, String origem) {}
    public record No(long id, String nome, String modelo) {}
    public record Aresta(long origem, long destino, String tipo, double peso) {}
    public record Vizinhanca(List<No> nos, List<Aresta> arestas) {}

    private final Driver driver;

    public GrafoService(Driver driver) {
        this.driver = driver;
    }

    void criarRestricoes(@Observes StartupEvent ev) {
        try {
            driver.executableQuery("CREATE CONSTRAINT carta_id IF NOT EXISTS FOR (c:Carta) REQUIRE c.id IS UNIQUE").execute();
        } catch (RuntimeException e) {
            LOG.warn("Não foi possível criar a constraint no Neo4j agora: " + e.getMessage());
        }
    }

    public void salvarCarta(long id, String nome, String modelo) {
        driver.executableQuery("MERGE (c:Carta {id: $id}) SET c.nome = $nome, c.modelo = $modelo")
                .withParameters(Map.of("id", id, "nome", nome, "modelo", modelo)).execute();
    }

    public void removerCarta(long id) {
        driver.executableQuery("MATCH (c:Carta {id: $id}) DETACH DELETE c")
                .withParameters(Map.of("id", id)).execute();
    }

    /** Recria as arestas SIMILAR calculadas automaticamente, preservando as cadastradas manualmente. */
    public void substituirSimilaresAutomaticas(long id, Map<Long, Double> similares) {
        List<Map<String, Object>> lista = new ArrayList<>();
        similares.forEach((outra, peso) -> lista.add(Map.of("id", outra, "peso", peso)));
        driver.executableQuery("""
                MATCH (c:Carta {id: $id})
                OPTIONAL MATCH (c)-[r:SIMILAR {origem: 'auto'}]-()
                DELETE r
                WITH DISTINCT c
                UNWIND $lista AS x
                MATCH (o:Carta {id: x.id})
                MERGE (c)-[r:SIMILAR]-(o)
                  ON CREATE SET r.peso = x.peso, r.origem = 'auto'
                """).withParameters(Map.of("id", id, "lista", lista)).execute();
    }

    public Relacao relacionar(long origem, long destino, TipoRelacao tipo, double peso) {
        if (origem == destino) throw ApiException.invalido("Uma carta não pode se relacionar com ela mesma");
        if (!(peso > 0 && peso <= 1)) throw ApiException.invalido("'peso' deve estar no intervalo (0, 1]");
        // O tipo vem de um enum, então interpolar o nome do relacionamento é seguro.
        var res = driver.executableQuery("""
                MATCH (a:Carta {id: $origem}), (b:Carta {id: $destino})
                MERGE (a)-[r:%s]-(b)
                SET r.peso = $peso, r.origem = 'manual'
                RETURN b.id AS id, b.nome AS nome, b.modelo AS modelo, type(r) AS tipo, r.peso AS peso, r.origem AS origem
                """.formatted(tipo.name()))
                .withParameters(Map.of("origem", origem, "destino", destino, "peso", peso)).execute();
        if (res.records().isEmpty()) throw ApiException.naoEncontrado("Carta de origem ou destino não existe no grafo");
        return relacao(res.records().getFirst());
    }

    public void removerRelacao(long origem, long destino, TipoRelacao tipo) {
        driver.executableQuery("MATCH (:Carta {id: $origem})-[r:%s]-(:Carta {id: $destino}) DELETE r".formatted(tipo.name()))
                .withParameters(Map.of("origem", origem, "destino", destino)).execute();
    }

    public List<Relacao> relacoesDiretas(long id) {
        var res = driver.executableQuery("""
                MATCH (:Carta {id: $id})-[r:SIMILAR|SINERGIA]-(b:Carta)
                RETURN b.id AS id, b.nome AS nome, b.modelo AS modelo, type(r) AS tipo, r.peso AS peso, r.origem AS origem
                ORDER BY r.peso DESC
                """).withParameters(Map.of("id", id)).execute();
        return res.records().stream().map(GrafoService::relacao).toList();
    }

    public List<Recomendacao> recomendar(long id, String tipo, int profundidade, int limite) {
        String tipos = tiposCypher(tipo);
        int grau = Math.clamp(profundidade, 1, 4);
        var res = driver.executableQuery("""
                MATCH p = (c:Carta {id: $id})-[:%s*1..%d]-(o:Carta)
                WHERE o <> c
                WITH o, p, reduce(s = 1.0, r IN relationships(p) | s * r.peso) AS score
                ORDER BY score DESC, length(p) ASC
                WITH o, collect({score: score, grau: length(p), tipos: [r IN relationships(p) | type(r)]})[0] AS melhor
                RETURN o.id AS id, o.nome AS nome, o.modelo AS modelo,
                       melhor.score AS score, melhor.grau AS grau, melhor.tipos AS caminho
                ORDER BY score DESC, grau ASC
                LIMIT $limite
                """.formatted(tipos, grau))
                .withParameters(Map.of("id", id, "limite", Math.clamp(limite, 1, 100))).execute();
        List<Recomendacao> out = new ArrayList<>();
        for (Record r : res.records()) {
            out.add(new Recomendacao(r.get("id").asLong(), r.get("nome").asString(null), r.get("modelo").asString(null),
                    Math.round(r.get("score").asDouble() * 1000) / 1000.0, r.get("grau").asInt(),
                    r.get("caminho").asList(Value::asString)));
        }
        return out;
    }

    /** Subgrafo ao redor de uma carta (para visualização). */
    public Vizinhanca vizinhanca(long id, int profundidade) {
        int grau = Math.clamp(profundidade, 1, 3);
        var res = driver.executableQuery("""
                MATCH p = (c:Carta {id: $id})-[:SIMILAR|SINERGIA*0..%d]-(o:Carta)
                WITH collect(DISTINCT o) AS nos, reduce(acc = [], rs IN collect(relationships(p)) | acc + rs) AS rels
                RETURN [n IN nos | {id: n.id, nome: n.nome, modelo: n.modelo}] AS nos,
                       [r IN rels | {origem: startNode(r).id, destino: endNode(r).id, tipo: type(r), peso: r.peso}] AS arestas
                """.formatted(grau)).withParameters(Map.of("id", id)).execute();
        Map<Long, No> nos = new LinkedHashMap<>();
        List<Aresta> arestas = new ArrayList<>();
        if (!res.records().isEmpty()) {
            Record r = res.records().getFirst();
            for (Value v : r.get("nos").values())
                nos.put(v.get("id").asLong(), new No(v.get("id").asLong(), v.get("nome").asString(null), v.get("modelo").asString(null)));
            java.util.Set<String> vistas = new java.util.HashSet<>();
            for (Value v : r.get("arestas").values())
                if (vistas.add(v.get("origem").asLong() + "-" + v.get("destino").asLong() + "-" + v.get("tipo").asString()))
                    arestas.add(new Aresta(v.get("origem").asLong(), v.get("destino").asLong(), v.get("tipo").asString(), v.get("peso").asDouble()));
        }
        return new Vizinhanca(new ArrayList<>(nos.values()), arestas);
    }

    private static String tiposCypher(String tipo) {
        if (tipo == null || tipo.isBlank() || tipo.equalsIgnoreCase("TODOS")) return "SIMILAR|SINERGIA";
        try {
            return TipoRelacao.valueOf(tipo.toUpperCase()).name();
        } catch (IllegalArgumentException e) {
            throw ApiException.invalido("'tipo' deve ser SIMILAR, SINERGIA ou TODOS");
        }
    }

    private static Relacao relacao(Record r) {
        return new Relacao(r.get("id").asLong(), r.get("nome").asString(null), r.get("modelo").asString(null),
                r.get("tipo").asString(), r.get("peso").asDouble(), r.get("origem").asString(null));
    }
}
