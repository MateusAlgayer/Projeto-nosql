package br.com.leilaotcg.leilao;

import br.com.leilaotcg.historico.HistoricoRepository;
import br.com.leilaotcg.historico.Registros.LanceHistorico;
import br.com.leilaotcg.historico.Registros.Venda;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.list.ListCommands;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

/**
 * Outbox para RNF03 ("nenhum lance persistido pode ser perdido"): se o Cassandra não confirmar
 * a escrita por quorum, o registro fica numa lista no Redis (AOF ligado) e é reenviado.
 * As escritas no Cassandra são idempotentes (mesma primary key), então reenviar é seguro.
 */
@ApplicationScoped
public class PendenciasHistorico {

    private static final Logger LOG = Logger.getLogger(PendenciasHistorico.class);

    public record Pendencia(String tipo, LanceHistorico lance, Venda venda) {}

    private final ListCommands<String, String> lista;
    private final ObjectMapper json;
    private final HistoricoRepository historico;

    public PendenciasHistorico(RedisDataSource redis, ObjectMapper json, HistoricoRepository historico) {
        this.lista = redis.list(String.class, String.class);
        this.json = json;
        this.historico = historico;
    }

    public void adicionarLance(LanceHistorico l) { adicionar(new Pendencia("LANCE", l, null)); }
    public void adicionarVenda(Venda v) { adicionar(new Pendencia("VENDA", null, v)); }

    public long tamanho() { return lista.llen(LeilaoChaves.PENDENCIAS_HISTORICO); }

    private void adicionar(Pendencia p) {
        lista.rpush(LeilaoChaves.PENDENCIAS_HISTORICO, json.writeValueAsString(p));
    }

    @Scheduled(every = "5s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void reprocessar() {
        for (int i = 0; i < 500; i++) {
            String item = lista.lindex(LeilaoChaves.PENDENCIAS_HISTORICO, 0);
            if (item == null) return;
            Pendencia p;
            try {
                p = json.readValue(item, Pendencia.class);
            } catch (JacksonException e) {
                LOG.error("Pendência inválida descartada: " + item, e);
                lista.lrem(LeilaoChaves.PENDENCIAS_HISTORICO, 1, item);
                continue;
            }
            try {
                if ("LANCE".equals(p.tipo())) historico.registrarLance(p.lance());
                else historico.registrarVenda(p.venda());
            } catch (RuntimeException e) {
                LOG.debug("Cassandra ainda indisponível; pendências serão reprocessadas depois");
                return;
            }
            lista.lrem(LeilaoChaves.PENDENCIAS_HISTORICO, 1, item);
        }
    }
}
