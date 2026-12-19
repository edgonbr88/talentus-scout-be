package com.talentus.scout.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AthleteFieldNormalizerMultiSportTest {

    @Test
    @DisplayName("El catálogo canónico contiene los 7 deportes y las 43 posiciones oficiales exactas")
    void canonicalCatalogHas7SportsAnd43Positions() {
        assertThat(AthleteFieldNormalizer.CANONICAL_SPORT_CODES)
                .containsExactly("FOOTBALL", "FUTSAL", "VOLLEYBALL", "BASKETBALL", "BASEBALL", "WATER_POLO", "TENNIS");

        int totalPositions = AthleteFieldNormalizer.CANONICAL_SPORT_CODES.stream()
                .mapToInt(code -> AthleteFieldNormalizer.getCanonicalPositionsForSport(code).size())
                .sum();

        assertThat(totalPositions).isEqualTo(43);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("FOOTBALL")).hasSize(10);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("FUTSAL")).hasSize(6);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("VOLLEYBALL")).hasSize(5);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("BASKETBALL")).hasSize(5);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("BASEBALL")).hasSize(10);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("WATER_POLO")).hasSize(6);
        assertThat(AthleteFieldNormalizer.getCanonicalPositionsForSport("TENNIS")).containsExactly("Tennis");
    }

    @Test
    @DisplayName("Normaliza códigos de deporte y sinónimos en español/inglés con default FOOTBALL")
    void normalizeSportCodeHandlesAliasesAndDefault() {
        assertThat(AthleteFieldNormalizer.normalizeSportCode(null)).isEqualTo("FOOTBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("   ")).isEqualTo("FOOTBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Fútbol")).isEqualTo("FOOTBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("soccer")).isEqualTo("FOOTBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Fútbol Sala")).isEqualTo("FUTSAL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Voleibol")).isEqualTo("VOLLEYBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Baloncesto")).isEqualTo("BASKETBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Béisbol")).isEqualTo("BASEBALL");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Polo Acuático")).isEqualTo("WATER_POLO");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("Tenis")).isEqualTo("TENNIS");
        assertThat(AthleteFieldNormalizer.normalizeSportCode("TENNIS")).isEqualTo("TENNIS");

        assertThatThrownBy(() -> AthleteFieldNormalizer.normalizeSportCode("SWIMMING"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Deporte inválido");
    }

    @Test
    @DisplayName("Retorna etiquetas de lateralidad correctas según la disciplina deportiva")
    void lateralityLabelsMatchSportSpecification() {
        assertThat(AthleteFieldNormalizer.getLateralityLabel("FOOTBALL")).isEqualTo("Pierna hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("FUTSAL")).isEqualTo("Pierna hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("VOLLEYBALL")).isEqualTo("Perfil hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("BASKETBALL")).isEqualTo("Perfil hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("BASEBALL")).isEqualTo("Perfil hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("WATER_POLO")).isEqualTo("Perfil hábil");
        assertThat(AthleteFieldNormalizer.getLateralityLabel("TENNIS")).isEqualTo("Mano hábil");
    }

    @Test
    @DisplayName("Para TENNIS autocompleta primaryPosition='Tennis', secondaryPosition=null y normaliza los 6 atributos opcionales")
    void tennisPositionDefaultsAndSportAttributesNormalization() {
        assertThat(AthleteFieldNormalizer.normalizePosition(null, "TENNIS", true)).isEqualTo("Tennis");
        assertThat(AthleteFieldNormalizer.normalizePosition("", "TENNIS", false)).isNull();

        Map<String, Object> normalized = AthleteFieldNormalizer.normalizeSportAttributes("TENNIS", Map.of(
                "backhandType", "Dos manos",
                "preferredSurface", "Arcilla",
                "utrRanking", "8.45",
                "federationRanking", "  ITF #412  ",
                "playModality", "Individual",
                "playStyle", "All-Court"
        ));

        assertThat(normalized)
                .containsEntry("backhandType", "DOS_MANOS")
                .containsEntry("preferredSurface", "ARCILLA")
                .containsEntry("utrRanking", new BigDecimal("8.45"))
                .containsEntry("federationRanking", "ITF #412")
                .containsEntry("playModality", "SINGLES")
                .containsEntry("playStyle", "ALL_COURT");

        assertThat(AthleteFieldNormalizer.normalizeSportAttributes("FOOTBALL", normalized)).isEmpty();

        assertThatThrownBy(() -> AthleteFieldNormalizer.normalizeSportAttributes("TENNIS", Map.of("utrRanking", "20.00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ranking UTR");
    }

    @Test
    @DisplayName("Todas las 42 posiciones canónicas se normalizan a sí mismas bajo su deporte")
    void allCanonicalPositionsRoundTripCleanly() {
        for (String sportCode : AthleteFieldNormalizer.CANONICAL_SPORT_CODES) {
            for (String position : AthleteFieldNormalizer.getCanonicalPositionsForSport(sportCode)) {
                assertThat(AthleteFieldNormalizer.normalizePosition(position, sportCode))
                        .isEqualTo(position);
            }
        }
    }

    @Test
    @DisplayName("Resuelve sinónimos por deporte y rechaza posiciones que pertenecen a otro deporte")
    void normalizesSportSpecificSynonymsAndRejectsCrossSportPositions() {
        // Sinónimos válidos
        assertThat(AthleteFieldNormalizer.normalizePosition("arquero", "FOOTBALL")).isEqualTo("Portero");
        assertThat(AthleteFieldNormalizer.normalizePosition("fijo", "FUTSAL")).isEqualTo("Cierre (Fijo)");
        assertThat(AthleteFieldNormalizer.normalizePosition("setter", "VOLLEYBALL")).isEqualTo("Levantador (Armador)");
        assertThat(AthleteFieldNormalizer.normalizePosition("point guard", "BASKETBALL")).isEqualTo("Base (Armador)");
        assertThat(AthleteFieldNormalizer.normalizePosition("shortstop", "BASEBALL")).isEqualTo("Campocorto (Shortstop)");
        assertThat(AthleteFieldNormalizer.normalizePosition("boya", "WATER_POLO")).isEqualTo("Boya (Centro Atacante)");

        // Retrocompatibilidad 2-arg (delega a FOOTBALL)
        assertThat(AthleteFieldNormalizer.normalizePosition("enganche", true)).isEqualTo("Mediocampista Ofensivo");

        // Posición de otro deporte debe rechazarse
        assertThatThrownBy(() -> AthleteFieldNormalizer.normalizePosition("Lanzador (Pitcher)", "FOOTBALL"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("FOOTBALL");
        assertThatThrownBy(() -> AthleteFieldNormalizer.normalizePosition("Delantero Centro", "BASKETBALL"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("BASKETBALL");
    }

    @Test
    @DisplayName("Resuelve grupos de filtro equivalentes por deporte específico")
    void equivalentPositionFilterValuesRespectSportScope() {
        List<String> baseballPitcher = AthleteFieldNormalizer.getEquivalentPositionFilterValues("pitcher", "BASEBALL");
        assertThat(baseballPitcher).contains("LANZADOR (PITCHER)", "PITCHER", "LANZADOR");

        List<String> basketBase = AthleteFieldNormalizer.getEquivalentPositionFilterValues("PG", "BASKETBALL");
        assertThat(basketBase).contains("BASE (ARMADOR)", "POINT GUARD", "PG");
    }
}
