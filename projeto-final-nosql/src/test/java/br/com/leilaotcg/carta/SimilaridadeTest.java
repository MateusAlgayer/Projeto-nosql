package br.com.leilaotcg.carta;

import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimilaridadeTest {

    @Test
    void jaccardDeConjuntosIguaisEhUm() {
        assertEquals(1.0, CartaService.jaccard(Set.of("a", "b"), Set.of("a", "b")));
    }

    @Test
    void jaccardParcialEVazio() {
        assertEquals(0.333, CartaService.jaccard(Set.of("a", "b"), Set.of("b", "c")));
        assertEquals(0.0, CartaService.jaccard(Set.of(), Set.of("a")));
    }

    @Test
    void caracteristicasIgnoramCaixaEUsamCamposCategoricos() {
        Document d = new Document("palavras_chave", List.of("Voar", " tempo "))
                .append("tipo", "Criatura").append("raridade", "Rara");
        Set<String> c = CartaService.caracteristicas(d);
        assertTrue(c.containsAll(Set.of("pc:voar", "pc:tempo", "tipo:criatura")));
        assertEquals(3, c.size(), "raridade não entra no cálculo");
    }
}
