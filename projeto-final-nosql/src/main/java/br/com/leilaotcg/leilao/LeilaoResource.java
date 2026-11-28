package br.com.leilaotcg.leilao;

import br.com.leilaotcg.leilao.LeilaoDtos.CartaEmAlta;
import br.com.leilaotcg.leilao.LeilaoDtos.CriarLeilao;
import br.com.leilaotcg.leilao.LeilaoDtos.DarLance;
import br.com.leilaotcg.leilao.LeilaoDtos.EstadoLeilao;
import br.com.leilaotcg.leilao.LeilaoDtos.LanceAceito;
import br.com.leilaotcg.leilao.LeilaoDtos.PosicaoRanking;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;

@Path("/leiloes")
@Tag(name = "Leilão ativo (Redis)")
public class LeilaoResource {

    private final LeilaoService leiloes;

    public LeilaoResource(LeilaoService leiloes) {
        this.leiloes = leiloes;
    }

    @POST
    @Operation(summary = "Cria um leilão para uma carta")
    public Response criar(CriarLeilao req) {
        return Response.status(201).entity(leiloes.criar(req)).build();
    }

    @GET
    @Operation(summary = "Lista leilões ativos (encerrando primeiro) ou encerrados recentemente")
    public List<EstadoLeilao> listar(@QueryParam("status") @DefaultValue("ativos") String status,
                                     @QueryParam("limite") @DefaultValue("50") int limite) {
        return "encerrados".equalsIgnoreCase(status) ? leiloes.encerrados(limite) : leiloes.ativos(limite);
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "RD01 – estado do leilão")
    public EstadoLeilao estado(@PathParam("id") long id) {
        return leiloes.estado(id);
    }

    @POST
    @Path("/{id}/lances")
    @Operation(summary = "RD02 – dá um lance (atômico; estende o cronômetro em 2 s)")
    public Response darLance(@PathParam("id") long id, DarLance req) {
        LanceAceito l = leiloes.darLance(id, req);
        return Response.status(201).entity(l).build();
    }

    @GET
    @Path("/{id}/ranking")
    @Operation(summary = "RD03 – top N lances do leilão")
    public List<PosicaoRanking> ranking(@PathParam("id") long id, @QueryParam("n") @DefaultValue("10") int n) {
        return leiloes.ranking(id, n);
    }

    @GET
    @Path("/em-alta")
    @Operation(summary = "Cartas com mais lances hoje (sorted set diário)")
    public List<CartaEmAlta> emAlta(@QueryParam("limite") @DefaultValue("10") int limite) {
        return leiloes.emAlta(limite);
    }
}
