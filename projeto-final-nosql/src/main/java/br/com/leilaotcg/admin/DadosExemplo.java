package br.com.leilaotcg.admin;

import java.util.List;
import java.util.Map;

/** Catálogo de exemplo: cada TCG com campos próprios, e variações (idioma/condição) da mesma carta. */
final class DadosExemplo {

    private DadosExemplo() {}

    /** Carta + preço de referência (NM) usado para gerar o histórico. */
    record Exemplo(Map<String, Object> carta, double precoBase) {}

    static List<Exemplo> cartas() {
        return List.of(
                // ---------------- Magic
                ex(180, campos("modelo_carta", "magic", "nome_carta", "Black Lotus", "estado_carta", "SP", "idioma", "EN",
                        "custo_mana", "{0}", "cor", "Incolor", "tipo", "Artefato", "raridade", "Rara", "edicao", "Unlimited",
                        "texto_principal", "{T}, Sacrifique o Black Lotus: Adicione três manas de qualquer cor.",
                        "palavras_chave", List.of("Mana", "Aceleração", "Power Nine"))),
                ex(320, campos("modelo_carta", "magic", "nome_carta", "Mox Sapphire", "estado_carta", "MP", "idioma", "EN",
                        "custo_mana", "{0}", "cor", "Incolor", "tipo", "Artefato", "raridade", "Rara", "edicao", "Unlimited",
                        "palavras_chave", List.of("Mana", "Aceleração", "Power Nine"))),
                ex(95, campos("modelo_carta", "magic", "nome_carta", "Tarmogoyf", "estado_carta", "NM", "idioma", "EN",
                        "custo_mana", "{1}{G}", "cor", "Verde", "tipo", "Criatura", "poder_resistencia", "*/1+*",
                        "raridade", "Mítica", "edicao", "Future Sight", "palavras_chave", List.of("Criatura", "Midrange"))),
                ex(85, campos("modelo_carta", "magic", "nome_carta", "Tarmogoyf", "estado_carta", "NM", "idioma", "PT",
                        "custo_mana", "{1}{G}", "cor", "Verde", "tipo", "Criatura", "poder_resistencia", "*/1+*",
                        "raridade", "Mítica", "edicao", "Future Sight", "palavras_chave", List.of("Criatura", "Midrange"),
                        "flavor", "O que é seu é dele, e o que é dele também.")),
                ex(60, campos("modelo_carta", "magic", "nome_carta", "Delver of Secrets", "estado_carta", "NM", "idioma", "EN",
                        "custo_mana", "{U}", "cor", "Azul", "tipo", "Criatura", "raridade", "Comum", "edicao", "Innistrad",
                        "texto_principal_verso", "Insectile Aberration – Voar", "palavras_chave", List.of("Voar", "Transformar", "Tempo"))),
                ex(140, campos("modelo_carta", "magic", "nome_carta", "Brainstorm", "estado_carta", "NM", "idioma", "JP",
                        "custo_mana", "{U}", "cor", "Azul", "tipo", "Mágica Instantânea", "raridade", "Comum", "edicao", "Ice Age",
                        "palavras_chave", List.of("Compra", "Tempo"))),
                // ---------------- Pokémon
                ex(2500, campos("modelo_carta", "pokemon", "nome_carta", "Charizard", "estado_carta", "NM", "idioma", "EN",
                        "hp", 120, "tipo_energia", "Fogo", "custo_energia", "4 Fogo", "fraqueza", "Água",
                        "texto_principal", "Fire Spin: 100 de dano. Descarte 2 energias.", "raridade", "Rara Holo",
                        "edicao", "Base Set", "palavras_chave", List.of("Estágio 2", "Holo", "Dragão"))),
                ex(1900, campos("modelo_carta", "pokemon", "nome_carta", "Charizard", "estado_carta", "SP", "idioma", "JP",
                        "hp", 120, "tipo_energia", "Fogo", "custo_energia", "4 Fogo", "fraqueza", "Água",
                        "raridade", "Rara Holo", "edicao", "Base Set", "palavras_chave", List.of("Estágio 2", "Holo", "Dragão"))),
                ex(400, campos("modelo_carta", "pokemon", "nome_carta", "Blastoise", "estado_carta", "NM", "idioma", "EN",
                        "hp", 100, "tipo_energia", "Água", "custo_energia", "3 Água", "fraqueza", "Elétrico",
                        "texto_secundario", "Rain Dance: anexe quantas energias Água quiser.", "raridade", "Rara Holo",
                        "edicao", "Base Set", "palavras_chave", List.of("Estágio 2", "Holo", "Aceleração de energia"))),
                ex(350, campos("modelo_carta", "pokemon", "nome_carta", "Venusaur", "estado_carta", "NM", "idioma", "PT",
                        "hp", 100, "tipo_energia", "Planta", "custo_energia", "4 Planta", "fraqueza", "Fogo",
                        "texto_secundario", "Energy Trans: mova energias Planta.", "raridade", "Rara Holo", "edicao", "Base Set",
                        "palavras_chave", List.of("Estágio 2", "Holo", "Aceleração de energia"))),
                ex(45, campos("modelo_carta", "pokemon", "nome_carta", "Pikachu", "estado_carta", "NM", "idioma", "PT",
                        "hp", 40, "tipo_energia", "Elétrico", "custo_energia", "1 Elétrico", "fraqueza", "Luta",
                        "flavor", "Quando vários destes Pokémon se juntam, sua eletricidade pode causar tempestades.",
                        "raridade", "Comum", "edicao", "Base Set", "palavras_chave", List.of("Básico"))),
                ex(30, campos("modelo_carta", "pokemon", "nome_carta", "Energy Retrieval", "estado_carta", "M", "idioma", "EN",
                        "tipo", "Treinador", "raridade", "Incomum", "edicao", "Base Set",
                        "texto_principal", "Descarte 1 carta e recupere até 2 energias básicas.",
                        "palavras_chave", List.of("Treinador", "Aceleração de energia"))),
                // ---------------- Yu-Gi-Oh!
                ex(700, campos("modelo_carta", "yugioh", "nome_carta", "Dragão Branco de Olhos Azuis", "estado_carta", "NM",
                        "idioma", "PT", "numero_estrelas", 8, "atributo", "LUZ", "tipo", "Dragão", "arquetipo", "Olhos Azuis",
                        "atk_def", "3000/2500", "raridade", "Ultra Rara", "edicao", "LOB",
                        "flavor", "Este dragão lendário é uma poderosa máquina de destruição.", "palavras_chave", List.of("Normal", "Olhos Azuis"))),
                ex(900, campos("modelo_carta", "yugioh", "nome_carta", "Blue-Eyes White Dragon", "estado_carta", "NM",
                        "idioma", "EN", "numero_estrelas", 8, "atributo", "LUZ", "tipo", "Dragão", "arquetipo", "Olhos Azuis",
                        "atk_def", "3000/2500", "raridade", "Ultra Rara", "edicao", "LOB", "palavras_chave", List.of("Normal", "Olhos Azuis"))),
                ex(250, campos("modelo_carta", "yugioh", "nome_carta", "Dragão Supremo de Olhos Azuis", "estado_carta", "NM",
                        "idioma", "PT", "numero_estrelas", 12, "atributo", "LUZ", "tipo", "Dragão", "arquetipo", "Olhos Azuis",
                        "atk_def", "4500/3800", "raridade", "Ultra Rara", "edicao", "SDK",
                        "texto_principal", "3 \"Dragão Branco de Olhos Azuis\"", "palavras_chave", List.of("Fusão", "Olhos Azuis"))),
                ex(500, campos("modelo_carta", "yugioh", "nome_carta", "Mago Negro", "estado_carta", "SP", "idioma", "PT",
                        "numero_estrelas", 7, "atributo", "TREVAS", "tipo", "Mago", "arquetipo", "Mago Negro",
                        "atk_def", "2500/2100", "raridade", "Ultra Rara", "edicao", "SDY", "palavras_chave", List.of("Normal", "Mago Negro"))),
                ex(180, campos("modelo_carta", "yugioh", "nome_carta", "Pequena Maga Negra", "estado_carta", "NM", "idioma", "JP",
                        "numero_estrelas", 6, "atributo", "TREVAS", "tipo", "Mago", "arquetipo", "Mago Negro",
                        "atk_def", "2000/1700", "raridade", "Secreta", "edicao", "MFC", "palavras_chave", List.of("Normal", "Mago Negro"))),
                ex(40, campos("modelo_carta", "yugioh", "nome_carta", "Polimerização", "estado_carta", "NM", "idioma", "PT",
                        "tipo", "Mágica", "raridade", "Comum", "edicao", "LOB",
                        "texto_principal", "Invoque por Invocação-Fusão 1 monstro de Fusão.", "palavras_chave", List.of("Fusão", "Mágica"))));
    }

    /** Sinergias manuais entre cartas (índices em {@link #cartas()}), com peso. */
    static List<double[]> sinergias() {
        return List.of(
                new double[]{0, 1, 0.95},   // Black Lotus + Mox Sapphire
                new double[]{4, 5, 0.85},   // Delver + Brainstorm
                new double[]{2, 5, 0.40},   // Goyf + Brainstorm
                new double[]{8, 11, 0.80},  // Blastoise + Energy Retrieval
                new double[]{6, 11, 0.55},  // Charizard + Energy Retrieval
                new double[]{9, 11, 0.70},  // Venusaur + Energy Retrieval
                new double[]{12, 14, 0.90}, // Olhos Azuis + Supremo
                new double[]{14, 17, 0.95}, // Supremo + Polimerização
                new double[]{15, 16, 0.85}  // Mago Negro + Pequena Maga Negra
        );
    }

    private static Map<String, Object> campos(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Exemplo ex(double preco, Map<String, Object> carta) {
        return new Exemplo(carta, preco);
    }
}
