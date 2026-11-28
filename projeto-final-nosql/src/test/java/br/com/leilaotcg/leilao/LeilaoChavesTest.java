package br.com.leilaotcg.leilao;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LeilaoChavesTest {

    /** As chaves de um leilão precisam da mesma hash tag para caírem no mesmo slot do Redis Cluster. */
    @Test
    void chavesDoMesmoLeilaoCompartilhamHashTag() {
        assertEquals("leilao:{45821}:estado", LeilaoChaves.estado(45821));
        assertEquals(tag(LeilaoChaves.estado(45821)), tag(LeilaoChaves.ranking(45821)));
        assertEquals(tag(LeilaoChaves.estado(45821)), tag(LeilaoChaves.lances(45821)));
    }

    private static String tag(String chave) {
        return chave.substring(chave.indexOf('{') + 1, chave.indexOf('}'));
    }
}
