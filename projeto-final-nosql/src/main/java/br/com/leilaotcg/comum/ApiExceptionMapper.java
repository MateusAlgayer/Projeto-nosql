package br.com.leilaotcg.comum;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.LinkedHashMap;
import java.util.Map;

@Provider
public class ApiExceptionMapper implements ExceptionMapper<ApiException> {

    @Override
    public Response toResponse(ApiException e) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("erro", e.codigo());
        corpo.put("mensagem", e.getMessage());
        corpo.putAll(e.detalhes());
        return Response.status(e.status()).type(MediaType.APPLICATION_JSON).entity(corpo).build();
    }
}
