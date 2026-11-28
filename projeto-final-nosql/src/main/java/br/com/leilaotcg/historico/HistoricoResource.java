package br.com.leilaotcg.historico;

import br.com.leilaotcg.carta.CartaService;
import br.com.leilaotcg.historico.Registros.LanceHistorico;
import br.com.leilaotcg.historico.Registros.PrecoCarta;
import br.com.leilaotcg.historico.Registros.VendaVendedor;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Path("/historico")
@Tag(name = "Histórico (Cassandra)")
public class HistoricoResource {

    public record ResumoPrecos(int vendas, BigDecimal minimo, BigDecimal maximo, BigDecimal media, BigDecimal mediana,
                               BigDecimal ultimo) {}
    public record HistoricoPrecos(long cartaId, String nomeCarta, int meses, ResumoPrecos resumo, List<PrecoCarta> vendas) {}
    public record ResumoVendedor(long vendedorId, int meses, int vendas, BigDecimal total, List<VendaVendedor> itens) {}

    private final HistoricoRepository historico;
    private final CartaService cartas;

    public HistoricoResource(HistoricoRepository historico, CartaService cartas) {
        this.historico = historico;
        this.cartas = cartas;
    }

    @GET
    @Path("/leiloes/{id}/lances")
    @Operation(summary = "RD04 – todos os lances de um leilão em ordem cronológica")
    public List<LanceHistorico> lances(@PathParam("id") long id, @QueryParam("limite") @DefaultValue("1000") int limite) {
        return historico.lances(id, limite);
    }

    @GET
    @Path("/cartas/{id}/precos")
    @Operation(summary = "RD05 – preços leiloados da carta nos últimos N meses (padrão 12) e estatísticas")
    public HistoricoPrecos precos(@PathParam("id") long id, @QueryParam("meses") @DefaultValue("12") int meses) {
        Map<String, Object> carta = cartas.buscar(id);
        List<PrecoCarta> vendas = historico.precos(id, meses);
        return new HistoricoPrecos(id, (String) carta.get("nome_carta"), meses, resumir(vendas), vendas);
    }

    @GET
    @Path("/vendedores/{id}/vendas")
    @Operation(summary = "Vendas de um vendedor nos últimos N meses (padrão 1 = mês atual)")
    public ResumoVendedor vendas(@PathParam("id") long id, @QueryParam("meses") @DefaultValue("1") int meses) {
        List<VendaVendedor> itens = historico.vendasVendedor(id, meses);
        BigDecimal total = itens.stream().map(VendaVendedor::valorFinal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ResumoVendedor(id, meses, itens.size(), total, itens);
    }

    static ResumoPrecos resumir(List<PrecoCarta> vendas) {
        if (vendas.isEmpty()) return new ResumoPrecos(0, null, null, null, null, null);
        List<BigDecimal> v = new ArrayList<>(vendas.stream().map(PrecoCarta::valorFinal).toList());
        BigDecimal ultimo = v.getLast(); // vendas vêm em ordem cronológica
        v.sort(BigDecimal::compareTo);
        BigDecimal soma = v.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        int n = v.size();
        BigDecimal mediana = n % 2 == 1 ? v.get(n / 2)
                : v.get(n / 2 - 1).add(v.get(n / 2)).divide(BigDecimal.TWO, 2, RoundingMode.HALF_UP);
        return new ResumoPrecos(n, v.getFirst(), v.getLast(), soma.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP),
                mediana, ultimo);
    }
}
