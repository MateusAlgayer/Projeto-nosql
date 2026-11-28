package br.com.leilaotcg.leilao;

import io.quarkus.redis.datasource.RedisDataSource;
import io.vertx.redis.client.Response;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** Executa scripts Lua via EVALSHA (com fallback para EVAL quando o script não está em cache). */
@ApplicationScoped
public class RedisScripts {

    public record Script(String fonte, String sha) {}

    public static final Script DAR_LANCE = carregar("/lua/dar_lance.lua");
    public static final Script ENCERRAR = carregar("/lua/encerrar_leilao.lua");

    private final RedisDataSource redis;

    public RedisScripts(RedisDataSource redis) {
        this.redis = redis;
    }

    public List<String> executar(Script script, List<String> chaves, String... argumentos) {
        try {
            return paraLista(redis.execute("EVALSHA", args(script.sha(), chaves, argumentos)));
        } catch (RuntimeException e) {
            if (e.getMessage() == null || !e.getMessage().contains("NOSCRIPT")) throw e;
            return paraLista(redis.execute("EVAL", args(script.fonte(), chaves, argumentos)));
        }
    }

    private static String[] args(String script, List<String> chaves, String... argumentos) {
        List<String> a = new ArrayList<>();
        a.add(script);
        a.add(String.valueOf(chaves.size()));
        a.addAll(chaves);
        a.addAll(List.of(argumentos));
        return a.toArray(String[]::new);
    }

    private static List<String> paraLista(Response resp) {
        List<String> out = new ArrayList<>();
        for (Response r : resp) out.add(r == null ? null : r.toString());
        return out;
    }

    private static Script carregar(String recurso) {
        try (InputStream in = RedisScripts.class.getResourceAsStream(recurso)) {
            String fonte = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            byte[] sha = MessageDigest.getInstance("SHA-1").digest(fonte.getBytes(StandardCharsets.UTF_8));
            return new Script(fonte, HexFormat.of().formatHex(sha));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
