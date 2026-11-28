package br.com.leilaotcg.carta;

import br.com.leilaotcg.comum.ApiException;
import br.com.leilaotcg.grafo.GrafoService;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * RD06 – Cartas no modelo de Documento. Cada documento tem os campos comuns e qualquer
 * quantidade de campos específicos do TCG/idioma (schema-on-read).
 */
@ApplicationScoped
public class CartaService {

    private static final Logger LOG = Logger.getLogger(CartaService.class);
    private static final double SIMILARIDADE_MINIMA = 0.2;

    private final MongoCollection<Document> cartas;
    private final MongoCollection<Document> contadores;
    private final GrafoService grafo;

    public CartaService(MongoClient mongo, @ConfigProperty(name = "quarkus.mongodb.database") String db,
                        GrafoService grafo) {
        this.cartas = mongo.getDatabase(db).getCollection("cartas");
        this.contadores = mongo.getDatabase(db).getCollection("contadores");
        this.grafo = grafo;
    }

    void criarIndices(@Observes StartupEvent ev) {
        try {
            cartas.createIndex(Indexes.ascending("id_carta"), new com.mongodb.client.model.IndexOptions().unique(true));
            cartas.createIndex(Indexes.ascending("modelo_carta", "nome_carta"));
            cartas.createIndex(Indexes.ascending(ModelosCarta.PALAVRAS_CHAVE));
        } catch (RuntimeException e) {
            LOG.warn("Não foi possível criar índices no MongoDB agora: " + e.getMessage());
        }
    }

    public Map<String, Object> criar(Map<String, Object> dados) {
        Document doc = normalizar(dados);
        long id = proximoId();
        doc.put("id_carta", id);
        doc.put("_id", id);
        cartas.insertOne(doc);
        sincronizarGrafo(doc);
        return paraMapa(doc);
    }

    public Map<String, Object> atualizar(long id, Map<String, Object> dados) {
        buscarDocumento(id);
        Document doc = normalizar(dados);
        doc.put("id_carta", id);
        doc.put("_id", id);
        cartas.replaceOne(Filters.eq("_id", id), doc);
        sincronizarGrafo(doc);
        return paraMapa(doc);
    }

    public void remover(long id) {
        if (cartas.deleteOne(Filters.eq("_id", id)).getDeletedCount() == 0) {
            throw ApiException.naoEncontrado("Carta " + id + " não encontrada");
        }
        grafo.removerCarta(id);
    }

    public Map<String, Object> buscar(long id) {
        return paraMapa(buscarDocumento(id));
    }

    public List<Map<String, Object>> listar(String modelo, String nome, String idioma, String estado,
                                            String campo, String valor, int limite, int pular) {
        List<Bson> filtros = new ArrayList<>();
        if (modelo != null && !modelo.isBlank()) filtros.add(Filters.eq("modelo_carta", modelo.toLowerCase(Locale.ROOT)));
        if (nome != null && !nome.isBlank())
            filtros.add(Filters.regex("nome_carta", Pattern.compile(Pattern.quote(nome), Pattern.CASE_INSENSITIVE)));
        if (idioma != null && !idioma.isBlank()) filtros.add(Filters.eq("idioma", idioma.toUpperCase(Locale.ROOT)));
        if (estado != null && !estado.isBlank()) filtros.add(Filters.eq("estado_carta", estado.toUpperCase(Locale.ROOT)));
        // Filtro por um campo dinâmico qualquer: o schema só é interpretado na leitura.
        if (campo != null && !campo.isBlank() && valor != null) {
            if (campo.startsWith("$") || campo.contains("\0")) throw ApiException.invalido("Campo inválido");
            filtros.add(Filters.or(Filters.eq(campo, valor),
                    Filters.regex(campo, Pattern.compile("^" + Pattern.quote(valor) + "$", Pattern.CASE_INSENSITIVE))));
        }
        Bson filtro = filtros.isEmpty() ? new Document() : Filters.and(filtros);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Document d : cartas.find(filtro).sort(Sorts.ascending("id_carta"))
                .skip(Math.max(pular, 0)).limit(Math.clamp(limite, 1, 500))) {
            out.add(paraMapa(d));
        }
        return out;
    }

    /** Busca em lote (usado para enriquecer leilões, ranking e recomendações). */
    public Map<Long, Map<String, Object>> buscarVarias(Collection<Long> ids) {
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        if (ids.isEmpty()) return out;
        for (Document d : cartas.find(Filters.in("_id", ids))) {
            out.put(((Number) d.get("_id")).longValue(), paraMapa(d));
        }
        return out;
    }

    public long contar() {
        return cartas.countDocuments();
    }

    private Document buscarDocumento(long id) {
        Document d = cartas.find(Filters.eq("_id", id)).first();
        if (d == null) throw ApiException.naoEncontrado("Carta " + id + " não encontrada");
        return d;
    }

    private long proximoId() {
        Document c = contadores.findOneAndUpdate(Filters.eq("_id", "cartas"), Updates.inc("valor", 1L),
                new FindOneAndUpdateOptions().upsert(true).returnDocument(ReturnDocument.AFTER));
        return ((Number) c.get("valor")).longValue();
    }

    private static Document normalizar(Map<String, Object> dados) {
        if (dados == null) throw ApiException.invalido("Corpo da requisição é obrigatório");
        Document doc = new Document();
        dados.forEach((k, v) -> {
            if (k == null || k.isBlank() || k.startsWith("$") || k.contains(".") || k.equals("_id")) return;
            if (v != null) doc.put(k, v);
        });
        String modelo = texto(doc, "modelo_carta").toLowerCase(Locale.ROOT);
        if (!ModelosCarta.MODELOS.contains(modelo))
            throw ApiException.invalido("'modelo_carta' deve ser um de " + ModelosCarta.MODELOS);
        String estado = texto(doc, "estado_carta").toUpperCase(Locale.ROOT);
        if (!ModelosCarta.ESTADOS.contains(estado))
            throw ApiException.invalido("'estado_carta' deve ser um de " + ModelosCarta.ESTADOS);
        String idioma = texto(doc, "idioma").toUpperCase(Locale.ROOT);
        if (!ModelosCarta.IDIOMAS.contains(idioma))
            throw ApiException.invalido("'idioma' deve ser um de " + ModelosCarta.IDIOMAS);
        if (texto(doc, "nome_carta").isBlank()) throw ApiException.invalido("'nome_carta' é obrigatório");
        doc.put("modelo_carta", modelo);
        doc.put("estado_carta", estado);
        doc.put("idioma", idioma);
        doc.put("nome_carta", texto(doc, "nome_carta").trim());
        return doc;
    }

    private static String texto(Document d, String campo) {
        Object v = d.get(campo);
        if (v == null) throw ApiException.invalido("'" + campo + "' é obrigatório");
        return v.toString();
    }

    private static Map<String, Object> paraMapa(Document d) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String c : ModelosCarta.CAMPOS_COMUNS) if (d.containsKey(c)) m.put(c, d.get(c));
        d.forEach((k, v) -> { if (!k.equals("_id") && !m.containsKey(k)) m.put(k, v); });
        return m;
    }

    // ------------------------------------------------------------------ grafo

    /**
     * Mantém o nó da carta no grafo e recalcula arestas SIMILAR automáticas com base em atributos
     * compartilhados (Jaccard entre palavras-chave e campos categóricos). Sinergias são manuais.
     */
    private void sincronizarGrafo(Document doc) {
        long id = ((Number) doc.get("_id")).longValue();
        try {
            grafo.salvarCarta(id, doc.getString("nome_carta"), doc.getString("modelo_carta"));
            Set<String> caracteristicas = caracteristicas(doc);
            List<Bson> ou = new ArrayList<>();
            ou.add(Filters.eq("nome_carta", doc.getString("nome_carta")));
            List<?> palavras = doc.get(ModelosCarta.PALAVRAS_CHAVE) instanceof List<?> l ? l : List.of();
            if (!palavras.isEmpty()) ou.add(Filters.in(ModelosCarta.PALAVRAS_CHAVE, palavras));
            for (String c : ModelosCarta.CAMPOS_CATEGORICOS) if (doc.get(c) != null) ou.add(Filters.eq(c, doc.get(c)));
            Bson filtro = Filters.and(Filters.eq("modelo_carta", doc.getString("modelo_carta")),
                    Filters.ne("_id", id), Filters.or(ou));
            Map<Long, Double> similares = new LinkedHashMap<>();
            for (Document outra : cartas.find(filtro).limit(200)) {
                double peso = Objects.equals(outra.getString("nome_carta"), doc.getString("nome_carta"))
                        ? 1.0 : jaccard(caracteristicas, caracteristicas(outra));
                if (peso >= SIMILARIDADE_MINIMA) similares.put(((Number) outra.get("_id")).longValue(), peso);
            }
            grafo.substituirSimilaresAutomaticas(id, similares);
        } catch (RuntimeException e) {
            LOG.error("Falha ao sincronizar carta " + id + " com o grafo", e);
        }
    }

    static Set<String> caracteristicas(Document d) {
        Set<String> s = new HashSet<>();
        if (d.get(ModelosCarta.PALAVRAS_CHAVE) instanceof List<?> l)
            for (Object o : l) if (o != null) s.add("pc:" + o.toString().trim().toLowerCase(Locale.ROOT));
        for (String c : ModelosCarta.CAMPOS_CATEGORICOS)
            if (d.get(c) != null) s.add(c + ":" + d.get(c).toString().trim().toLowerCase(Locale.ROOT));
        return s;
    }

    static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b);
        Set<String> uniao = new HashSet<>(a);
        uniao.addAll(b);
        return Math.round(1000.0 * inter.size() / uniao.size()) / 1000.0;
    }
}
