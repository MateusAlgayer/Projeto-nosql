package br.com.leilaotcg.comum;

import java.util.Map;

/** Erro de negócio com status HTTP e código legível pela interface. */
public class ApiException extends RuntimeException {

    private final int status;
    private final String codigo;
    private final Map<String, Object> detalhes;

    public ApiException(int status, String codigo, String mensagem) {
        this(status, codigo, mensagem, Map.of());
    }

    public ApiException(int status, String codigo, String mensagem, Map<String, Object> detalhes) {
        super(mensagem);
        this.status = status;
        this.codigo = codigo;
        this.detalhes = detalhes;
    }

    public static ApiException naoEncontrado(String mensagem) {
        return new ApiException(404, "NAO_ENCONTRADO", mensagem);
    }

    public static ApiException invalido(String mensagem) {
        return new ApiException(400, "REQUISICAO_INVALIDA", mensagem);
    }

    public int status() { return status; }
    public String codigo() { return codigo; }
    public Map<String, Object> detalhes() { return detalhes; }
}
