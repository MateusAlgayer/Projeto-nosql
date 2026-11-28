package br.com.leilaotcg.carta;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Campos comuns obrigatórios e "schemas sugeridos" por modelo de TCG.
 * Os schemas sugeridos NÃO são impostos na escrita (schema-on-read): servem para a interface
 * montar formulários; qualquer campo extra é aceito e armazenado como veio.
 */
public final class ModelosCarta {

    private ModelosCarta() {}

    public static final List<String> CAMPOS_COMUNS =
            List.of("id_carta", "modelo_carta", "nome_carta", "estado_carta", "idioma");

    public static final Set<String> MODELOS = Set.of("pokemon", "magic", "yugioh");
    /** Condições: Mint, Near Mint, Slightly Played, Moderately Played, Heavily Played, Damaged. */
    public static final List<String> ESTADOS = List.of("M", "NM", "SP", "MP", "HP", "D");
    public static final List<String> IDIOMAS = List.of("PT", "EN", "JP", "ES");

    /** Campo que contém uma lista de palavras-chave usada no cálculo de similaridade. */
    public static final String PALAVRAS_CHAVE = "palavras_chave";
    /** Campos categóricos que, se iguais, aproximam duas cartas. */
    public static final List<String> CAMPOS_CATEGORICOS =
            List.of("tipo", "tipo_energia", "atributo", "cor", "arquetipo", "edicao");

    public record CampoSugerido(String nome, String tipo, String descricao) {}

    public static Map<String, List<CampoSugerido>> sugeridos() {
        Map<String, List<CampoSugerido>> m = new LinkedHashMap<>();
        m.put("magic", List.of(
                new CampoSugerido("custo_mana", "texto", "Ex.: {2}{U}{U}"),
                new CampoSugerido("cor", "texto", "Branco, Azul, Preto, Vermelho, Verde, Incolor"),
                new CampoSugerido("tipo", "texto", "Criatura, Mágica Instantânea, Feitiço..."),
                new CampoSugerido("texto_principal", "texto", "Texto de regras"),
                new CampoSugerido("texto_principal_verso", "texto", "Para cartas dupla-face"),
                new CampoSugerido("flavor", "texto", "Texto de ambientação"),
                new CampoSugerido("poder_resistencia", "texto", "Ex.: 3/3"),
                new CampoSugerido("raridade", "texto", "Comum, Incomum, Rara, Mítica"),
                new CampoSugerido("edicao", "texto", "Coleção"),
                new CampoSugerido(PALAVRAS_CHAVE, "lista", "Voar, Atropelar, ...")));
        m.put("pokemon", List.of(
                new CampoSugerido("hp", "numero", "Pontos de vida"),
                new CampoSugerido("tipo_energia", "texto", "Fogo, Água, Planta, Elétrico..."),
                new CampoSugerido("custo_energia", "texto", "Custo do ataque principal"),
                new CampoSugerido("texto_principal", "texto", "Ataques e habilidades"),
                new CampoSugerido("texto_secundario", "texto", "Habilidade secundária"),
                new CampoSugerido("fraqueza", "texto", "Tipo de fraqueza"),
                new CampoSugerido("flavor", "texto", "Texto da Pokédex"),
                new CampoSugerido("raridade", "texto", "Comum, Rara Holo, Ultra Rara..."),
                new CampoSugerido("edicao", "texto", "Coleção"),
                new CampoSugerido(PALAVRAS_CHAVE, "lista", "EX, V, Estágio 2, ...")));
        m.put("yugioh", List.of(
                new CampoSugerido("numero_estrelas", "numero", "Nível / estrelas"),
                new CampoSugerido("atributo", "texto", "LUZ, TREVAS, FOGO..."),
                new CampoSugerido("tipo", "texto", "Dragão, Mago, Guerreiro..."),
                new CampoSugerido("arquetipo", "texto", "Ex.: Olhos Azuis"),
                new CampoSugerido("atk_def", "texto", "Ex.: 3000/2500"),
                new CampoSugerido("texto_principal", "texto", "Efeito"),
                new CampoSugerido("raridade", "texto", "Comum, Super Rara, Ultra Rara, Secreta"),
                new CampoSugerido("edicao", "texto", "Coleção"),
                new CampoSugerido(PALAVRAS_CHAVE, "lista", "Efeito, Fusão, Sincro, ...")));
        return m;
    }
}
