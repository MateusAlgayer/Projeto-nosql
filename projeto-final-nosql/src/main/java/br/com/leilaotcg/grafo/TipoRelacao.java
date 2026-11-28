package br.com.leilaotcg.grafo;

/** Tipos de aresta ponderada entre cartas. */
public enum TipoRelacao {
    /** Cartas parecidas (mesma carta em outra variação, mesmas palavras-chave, tipo...). */
    SIMILAR,
    /** Cartas que funcionam bem juntas em um deck. */
    SINERGIA
}
