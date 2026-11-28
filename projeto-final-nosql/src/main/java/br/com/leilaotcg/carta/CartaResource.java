package br.com.leilaotcg.carta;

import br.com.leilaotcg.grafo.GrafoService;
import br.com.leilaotcg.grafo.GrafoService.Recomendacao;
import br.com.leilaotcg.grafo.GrafoService.Relacao;
import br.com.leilaotcg.grafo.GrafoService.Vizinhanca;
import br.com.leilaotcg.grafo.TipoRelacao;
import br.com.leilaotcg.comum.ApiException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.Map;

@Path("/cartas")
@Tag(name = "Cartas (MongoDB) e recomendações (Neo4j)")
public class CartaResource {

    public record NovaRelacao(Long destinoId, String tipo, Double peso) {}

    private final CartaService cartas;
    private final GrafoService grafo;

    public CartaResource(CartaService cartas, GrafoService grafo) {
        this.cartas = cartas;
        this.grafo = grafo;
    }

    @GET
    @Path("/modelos")
    @Operation(summary = "Campos comuns, valores válidos e campos sugeridos por TCG")
    public Map<String, Object> modelos() {
        return Map.of("campos_comuns", ModelosCarta.CAMPOS_COMUNS,
                "modelos", ModelosCarta.MODELOS.stream().sorted().toList(),
                "estados", ModelosCarta.ESTADOS,
                "idiomas", ModelosCarta.IDIOMAS,
                "campos_sugeridos", ModelosCarta.sugeridos());
    }

    @GET
    @Operation(summary = "RD06 – busca cartas (filtros comuns ou por qualquer campo dinâmico)")
    public List<Map<String, Object>> listar(@QueryParam("modelo") String modelo, @QueryParam("nome") String nome,
                                            @QueryParam("idioma") String idioma, @QueryParam("estado") String estado,
                                            @QueryParam("campo") String campo, @QueryParam("valor") String valor,
                                            @QueryParam("limite") @DefaultValue("100") int limite,
                                            @QueryParam("pular") @DefaultValue("0") int pular) {
        return cartas.listar(modelo, nome, idioma, estado, campo, valor, limite, pular);
    }

    @POST
    @Operation(summary = "RD06 – cadastra uma carta (campos comuns + quaisquer atributos)")
    public Response criar(Map<String, Object> dados) {
        return Response.status(201).entity(cartas.criar(dados)).build();
    }

    @GET
    @Path("/{id}")
    public Map<String, Object> buscar(@PathParam("id") long id) {
        return cartas.buscar(id);
    }

    @PUT
    @Path("/{id}")
    public Map<String, Object> atualizar(@PathParam("id") long id, Map<String, Object> dados) {
        return cartas.atualizar(id, dados);
    }

    @DELETE
    @Path("/{id}")
    public Response remover(@PathParam("id") long id) {
        cartas.remover(id);
        return Response.noContent().build();
    }

    // ------------------------------------------------------------------ grafo

    @GET
    @Path("/{id}/recomendacoes")
    @Operation(summary = "RD07 – cartas similares/sinérgicas até N graus, ordenadas pelo produto dos pesos")
    public List<Recomendacao> recomendacoes(@PathParam("id") long id,
                                            @QueryParam("tipo") @DefaultValue("TODOS") String tipo,
                                            @QueryParam("profundidade") @DefaultValue("2") int profundidade,
                                            @QueryParam("limite") @DefaultValue("10") int limite) {
        return grafo.recomendar(id, tipo, profundidade, limite);
    }

    @GET
    @Path("/{id}/relacoes")
    public List<Relacao> relacoes(@PathParam("id") long id) {
        return grafo.relacoesDiretas(id);
    }

    @POST
    @Path("/{id}/relacoes")
    @Operation(summary = "Cria/atualiza uma aresta ponderada manual (SIMILAR ou SINERGIA)")
    public Relacao relacionar(@PathParam("id") long id, NovaRelacao req) {
        if (req == null || req.destinoId() == null || req.peso() == null || req.tipo() == null)
            throw ApiException.invalido("'destino_id', 'tipo' e 'peso' são obrigatórios");
        return grafo.relacionar(id, req.destinoId(), tipo(req.tipo()), req.peso());
    }

    @DELETE
    @Path("/{id}/relacoes/{destino}")
    public Response removerRelacao(@PathParam("id") long id, @PathParam("destino") long destino,
                                   @QueryParam("tipo") @DefaultValue("SINERGIA") String tipo) {
        grafo.removerRelacao(id, destino, tipo(tipo));
        return Response.noContent().build();
    }

    @GET
    @Path("/{id}/grafo")
    @Operation(summary = "Subgrafo ao redor da carta, para visualização")
    public Vizinhanca vizinhanca(@PathParam("id") long id, @QueryParam("profundidade") @DefaultValue("1") int profundidade) {
        return grafo.vizinhanca(id, profundidade);
    }

    private static TipoRelacao tipo(String t) {
        try {
            return TipoRelacao.valueOf(t.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw ApiException.invalido("'tipo' deve ser SIMILAR ou SINERGIA");
        }
    }
}
