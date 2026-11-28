package br.com.leilaotcg.leilao;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

/** Varre o índice de leilões ativos e encerra os que tiveram o cronômetro zerado. */
@ApplicationScoped
public class EncerramentoJob {

    private static final Logger LOG = Logger.getLogger(EncerramentoJob.class);

    private final LeilaoService leiloes;

    public EncerramentoJob(LeilaoService leiloes) {
        this.leiloes = leiloes;
    }

    @Scheduled(every = "PT0.5S", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void executar() {
        try {
            for (String id : leiloes.candidatosAEncerrar(200)) {
                try {
                    leiloes.encerrar(Long.parseLong(id));
                } catch (RuntimeException e) {
                    LOG.error("Erro ao encerrar leilão " + id, e);
                }
            }
        } catch (RuntimeException e) {
            LOG.debug("Redis indisponível para o job de encerramento: " + e.getMessage());
        }
    }
}
