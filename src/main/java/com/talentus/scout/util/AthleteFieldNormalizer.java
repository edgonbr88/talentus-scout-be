package com.talentus.scout.util;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Period;
import java.util.*;

/**
 * Utilidad compartida para normalizar campos categóricos de atletas (género, posiciones,
 * pie dominante y nacionalidad) de forma insensible a mayúsculas, minúsculas y acentos,
 * y resolver sinónimos equivalentes en consultas y filtros del directorio.
 */
public final class AthleteFieldNormalizer {

    public static final String DEFAULT_SPORT_CODE = "FOOTBALL";

    public static final List<String> CANONICAL_SPORT_CODES = List.of(
            "FOOTBALL",
            "FUTSAL",
            "VOLLEYBALL",
            "BASKETBALL",
            "BASEBALL",
            "WATER_POLO"
    );

    public static final Map<String, String> SPORT_LATERALITY_LABELS = Map.of(
            "FOOTBALL", "Pierna hábil",
            "FUTSAL", "Pierna hábil",
            "VOLLEYBALL", "Perfil hábil",
            "BASKETBALL", "Perfil hábil",
            "BASEBALL", "Perfil hábil",
            "WATER_POLO", "Perfil hábil"
    );

    public static final Map<String, String> SPORT_DISPLAY_NAMES = Map.of(
            "FOOTBALL", "Fútbol",
            "FUTSAL", "Futsal",
            "VOLLEYBALL", "Voleibol",
            "BASKETBALL", "Básquetbol",
            "BASEBALL", "Béisbol",
            "WATER_POLO", "Waterpolo"
    );

    public static final List<String> CANONICAL_GENDERS_DISPLAY = List.of("Masculino", "Femenino");

    public static final List<String> CANONICAL_POSITIONS = List.of(
            "Portero",
            "Defensa Central",
            "Lateral Derecho",
            "Lateral Izquierdo",
            "Mediocampista Defensivo",
            "Mediocampista Central",
            "Mediocampista Ofensivo",
            "Extremo Derecho",
            "Extremo Izquierdo",
            "Delantero Centro"
    );

    public static final Map<String, List<String>> CANONICAL_POSITIONS_BY_SPORT = Map.of(
            "FOOTBALL", CANONICAL_POSITIONS,
            "FUTSAL", List.of(
                    "Portero",
                    "Cierre (Fijo)",
                    "Ala Derecho",
                    "Ala Izquierdo",
                    "Pívot",
                    "Universal"
            ),
            "VOLLEYBALL", List.of(
                    "Levantador (Armador)",
                    "Opuesto",
                    "Punta Receptor (Atacante Exterior)",
                    "Central (Bloqueador Central)",
                    "Líbero"
            ),
            "BASKETBALL", List.of(
                    "Base (Armador)",
                    "Escolta",
                    "Alero",
                    "Ala-Pívot",
                    "Pívot (Centro)"
            ),
            "BASEBALL", List.of(
                    "Lanzador (Pitcher)",
                    "Receptor (Catcher)",
                    "Primera Base (1B)",
                    "Segunda Base (2B)",
                    "Tercera Base (3B)",
                    "Campocorto (Shortstop)",
                    "Jardinero Izquierdo (LF)",
                    "Jardinero Central (CF)",
                    "Jardinero Derecho (RF)",
                    "Bateador Designado / Utility"
            ),
            "WATER_POLO", List.of(
                    "Portero",
                    "Boya (Centro Atacante)",
                    "Defensa de Boya (Marcador Central)",
                    "Extremo Derecho",
                    "Extremo Izquierdo",
                    "Lateral / Armador"
            )
    );

    private static final Map<String, String> SPORT_CODE_MAP = Map.ofEntries(
            Map.entry("FOOTBALL", "FOOTBALL"),
            Map.entry("FUTBOL", "FOOTBALL"),
            Map.entry("FUTBOL CAMPO", "FOOTBALL"),
            Map.entry("FUTBOL 11", "FOOTBALL"),
            Map.entry("SOCCER", "FOOTBALL"),
            Map.entry("BALOMPIE", "FOOTBALL"),
            Map.entry("FUTSAL", "FUTSAL"),
            Map.entry("FUTBOL SALA", "FUTSAL"),
            Map.entry("FUTBOL DE SALA", "FUTSAL"),
            Map.entry("MICROFUTBOL", "FUTSAL"),
            Map.entry("FUTBOLITO", "FUTSAL"),
            Map.entry("FUTBOL 5", "FUTSAL"),
            Map.entry("VOLLEYBALL", "VOLLEYBALL"),
            Map.entry("VOLEIBOL", "VOLLEYBALL"),
            Map.entry("VOLEY", "VOLLEYBALL"),
            Map.entry("VOLEYBOL", "VOLLEYBALL"),
            Map.entry("VOLLEY", "VOLLEYBALL"),
            Map.entry("BASKETBALL", "BASKETBALL"),
            Map.entry("BASQUETBOL", "BASKETBALL"),
            Map.entry("BALONCESTO", "BASKETBALL"),
            Map.entry("BASQUET", "BASKETBALL"),
            Map.entry("BASKET", "BASKETBALL"),
            Map.entry("BASEBALL", "BASEBALL"),
            Map.entry("BEISBOL", "BASEBALL"),
            Map.entry("WATER POLO", "WATER_POLO"),
            Map.entry("WATERPOLO", "WATER_POLO"),
            Map.entry("POLO ACUATICO", "WATER_POLO"),
            Map.entry("POLO DE AGUA", "WATER_POLO")
    );

    public static final List<String> CANONICAL_FEET_DISPLAY = List.of("Derecho", "Izquierdo", "Ambidiestro");

    public static final List<String> AUTHORIZED_COUNTRIES = List.of(
            "Venezuela", "Colombia", "Chile", "Perú", "Ecuador", "Bolivia"
    );

    public static final int MIN_FORMATIVE_AGE = 4;
    public static final int MAX_FORMATIVE_AGE = 21;

    private static final Set<String> EMPTY_MARKERS = Set.of(
            "", "NINGUNA", "NINGUNO", "NO APLICA", "N/A", "NA", "-", "NULL"
    );

    private static final Map<String, String> GENDER_MAP = Map.ofEntries(
            Map.entry("MALE", "MALE"),
            Map.entry("M", "MALE"),
            Map.entry("MASCULINO", "MALE"),
            Map.entry("MASCULINA", "MALE"),
            Map.entry("HOMBRE", "MALE"),
            Map.entry("VARON", "MALE"),
            Map.entry("CHICO", "MALE"),
            Map.entry("NINO", "MALE"),
            Map.entry("FEMALE", "FEMALE"),
            Map.entry("F", "FEMALE"),
            Map.entry("FEMENINO", "FEMALE"),
            Map.entry("FEMENINA", "FEMALE"),
            Map.entry("MUJER", "FEMALE"),
            Map.entry("DAMA", "FEMALE"),
            Map.entry("CHICA", "FEMALE"),
            Map.entry("NINA", "FEMALE")
    );

    private static final Map<String, String> FOOT_MAP = Map.ofEntries(
            Map.entry("DERECHO", "DERECHO"),
            Map.entry("DERECHA", "DERECHO"),
            Map.entry("DIESTRO", "DERECHO"),
            Map.entry("DIESTRA", "DERECHO"),
            Map.entry("RIGHT", "DERECHO"),
            Map.entry("R", "DERECHO"),
            Map.entry("D", "DERECHO"),
            Map.entry("IZQUIERDO", "IZQUIERDO"),
            Map.entry("IZQUIERDA", "IZQUIERDO"),
            Map.entry("ZURDO", "IZQUIERDO"),
            Map.entry("ZURDA", "IZQUIERDO"),
            Map.entry("LEFT", "IZQUIERDO"),
            Map.entry("L", "IZQUIERDO"),
            Map.entry("I", "IZQUIERDO"),
            Map.entry("Z", "IZQUIERDO"),
            Map.entry("AMBIDIESTRO", "AMBIDIESTRO"),
            Map.entry("AMBIDIESTRA", "AMBIDIESTRO"),
            Map.entry("AMBIDEXTROUS", "AMBIDIESTRO"),
            Map.entry("AMBIDEXTRO", "AMBIDIESTRO"),
            Map.entry("AMBOS", "AMBIDIESTRO"),
            Map.entry("BOTH", "AMBIDIESTRO"),
            Map.entry("A", "AMBIDIESTRO")
    );

    private static final Map<String, List<String>> FOOT_FILTER_GROUPS = Map.of(
            "DERECHO", List.of("DERECHO", "DERECHA", "DIESTRO", "DIESTRA", "RIGHT"),
            "IZQUIERDO", List.of("IZQUIERDO", "IZQUIERDA", "ZURDO", "ZURDA", "LEFT"),
            "AMBIDIESTRO", List.of("AMBIDIESTRO", "AMBIDIESTRA", "AMBIDEXTROUS", "AMBIDEXTRO", "AMBOS", "BOTH")
    );

    private static final Map<String, Map<String, String>> POSITIONS_BY_SPORT_MAP = new HashMap<>();
    private static final Map<String, Map<String, List<String>>> POSITION_FILTER_GROUPS_BY_SPORT = new HashMap<>();

    static {
        // Fútbol (10)
        registerPosition("FOOTBALL", "Portero", List.of("PORTERO", "ARQUERO", "GUARDAMETA", "GOALKEEPER", "GK", "POR", "1"));
        registerPosition("FOOTBALL", "Defensa Central", List.of("DEFENSA CENTRAL", "DEFENSA_CENTRAL", "CENTRAL", "ZAGUERO", "ZAGUERO CENTRAL", "DEFENSOR CENTRAL", "DEFENSA", "DFC", "CB"));
        registerPosition("FOOTBALL", "Lateral Derecho", List.of("LATERAL DERECHO", "LATERAL_DERECHO", "CARRILERO DERECHO", "MARCADOR DERECHO", "LD", "RB", "LATERAL"));
        registerPosition("FOOTBALL", "Lateral Izquierdo", List.of("LATERAL IZQUIERDO", "LATERAL_IZQUIERDO", "CARRILERO IZQUIERDO", "MARCADOR IZQUIERDO", "LI", "LB", "LATERAL"));
        registerPosition("FOOTBALL", "Mediocampista Defensivo", List.of("MEDIOCAMPISTA DEFENSIVO", "MEDIOCAMPISTA_DEFENSIVO", "PIVOTE DEFENSIVO", "PIVOTE_DEFENSIVO", "PIVOTE", "VOLANTE DEFENSIVO", "VOLANTE DE MARCA", "CONTENCION", "MEDIO DEFENSIVO", "MCD", "CDM"));
        registerPosition("FOOTBALL", "Mediocampista Central", List.of("MEDIOCAMPISTA CENTRAL", "MEDIOCAMPISTA_CENTRAL", "MEDIOCENTRO", "MEDIOCAMPISTA", "VOLANTE CENTRAL", "VOLANTE MIXTO", "VOLANTE", "INTERIOR", "MC", "CM"));
        registerPosition("FOOTBALL", "Mediocampista Ofensivo", List.of("MEDIOCAMPISTA OFENSIVO", "MEDIOCAMPISTA_OFENSIVO", "MEDIAPUNTA", "MEDIA PUNTA", "ENGANCHE", "VOLANTE OFENSIVO", "VOLANTE CREATIVO", "CREATIVO", "MCO", "CAM", "10"));
        registerPosition("FOOTBALL", "Extremo Derecho", List.of("EXTREMO DERECHO", "EXTREMO_DERECHO", "PUNTERO DERECHO", "ALA DERECHO", "VOLANTE DERECHO", "ED", "RW"));
        registerPosition("FOOTBALL", "Extremo Izquierdo", List.of("EXTREMO IZQUIERDO", "EXTREMO_IZQUIERDO", "PUNTERO IZQUIERDO", "ALA IZQUIERDO", "VOLANTE IZQUIERDO", "EI", "LW"));
        registerPosition("FOOTBALL", "Delantero Centro", List.of("DELANTERO CENTRO", "DELANTERO_CENTRO", "CENTRODELANTERO", "CENTRO DELANTERO", "DELANTERO", "ATACANTE", "PUNTA", "ARIETE", "GOLEADOR", "STRIKER", "DC", "ST", "CF", "9"));

        // Futsal (6)
        registerPosition("FUTSAL", "Portero", List.of("PORTERO", "ARQUERO", "GUARDAMETA", "GOALKEEPER", "GK", "POR"));
        registerPosition("FUTSAL", "Cierre (Fijo)", List.of("CIERRE (FIJO)", "CIERRE FIJO", "CIERRE", "FIJO", "DEFENSA", "DEFENSOR", "FIXO"));
        registerPosition("FUTSAL", "Ala Derecho", List.of("ALA DERECHO", "ALA_DERECHO", "ALA DERECHA", "EXTREMO DERECHO", "LATERAL DERECHO", "ALA"));
        registerPosition("FUTSAL", "Ala Izquierdo", List.of("ALA IZQUIERDO", "ALA_IZQUIERDO", "ALA IZQUIERDA", "EXTREMO IZQUIERDO", "LATERAL IZQUIERDO", "ALA"));
        registerPosition("FUTSAL", "Pívot", List.of("PIVOT", "PIVOTE", "DELANTERO", "ATACANTE", "PUNTA"));
        registerPosition("FUTSAL", "Universal", List.of("UNIVERSAL", "POLIVALENTE", "COMODIN", "ALL AROUND"));

        // Voleibol (5)
        registerPosition("VOLLEYBALL", "Levantador (Armador)", List.of("LEVANTADOR (ARMADOR)", "LEVANTADOR ARMADOR", "LEVANTADOR", "ARMADOR", "COLOCADOR", "SETTER", "PASADOR"));
        registerPosition("VOLLEYBALL", "Opuesto", List.of("OPUESTO", "OPPOSITE", "OPPOSITE HITTER", "ATACANTE OPUESTO", "OP"));
        registerPosition("VOLLEYBALL", "Punta Receptor (Atacante Exterior)", List.of("PUNTA RECEPTOR (ATACANTE EXTERIOR)", "PUNTA RECEPTOR ATACANTE EXTERIOR", "PUNTA RECEPTOR", "PUNTA", "RECEPTOR", "ATACANTE EXTERIOR", "OUTSIDE HITTER", "BANDA", "EXTERIOR"));
        registerPosition("VOLLEYBALL", "Central (Bloqueador Central)", List.of("CENTRAL (BLOQUEADOR CENTRAL)", "CENTRAL BLOQUEADOR CENTRAL", "CENTRAL", "BLOQUEADOR CENTRAL", "BLOQUEADOR", "MIDDLE BLOCKER", "MB"));
        registerPosition("VOLLEYBALL", "Líbero", List.of("LIBERO", "LIB", "DEFENSA ESPECIALISTA"));

        // Básquetbol (5)
        registerPosition("BASKETBALL", "Base (Armador)", List.of("BASE (ARMADOR)", "BASE ARMADOR", "BASE", "ARMADOR", "PILOTO", "POINT GUARD", "PG", "1"));
        registerPosition("BASKETBALL", "Escolta", List.of("ESCOLTA", "AYUDA BASE", "SHOOTING GUARD", "SG", "2"));
        registerPosition("BASKETBALL", "Alero", List.of("ALERO", "SMALL FORWARD", "SF", "3"));
        registerPosition("BASKETBALL", "Ala-Pívot", List.of("ALA-PIVOT", "ALA PIVOT", "ALAPIVOT", "ALA PIVOTE", "POWER FORWARD", "PF", "4"));
        registerPosition("BASKETBALL", "Pívot (Centro)", List.of("PIVOT (CENTRO)", "PIVOT CENTRO", "PIVOT", "PIVOTE", "CENTRO", "POSTE", "CENTER", "C", "5"));

        // Béisbol (10)
        registerPosition("BASEBALL", "Lanzador (Pitcher)", List.of("LANZADOR (PITCHER)", "LANZADOR PITCHER", "LANZADOR", "PITCHER", "ABRIDOR", "RELEVISTA", "CERRADOR", "P", "RHP", "LHP"));
        registerPosition("BASEBALL", "Receptor (Catcher)", List.of("RECEPTOR (CATCHER)", "RECEPTOR CATCHER", "RECEPTOR", "CATCHER", "C"));
        registerPosition("BASEBALL", "Primera Base (1B)", List.of("PRIMERA BASE (1B)", "PRIMERA BASE 1B", "PRIMERA BASE", "1B", "FIRST BASE", "INICIALISTA"));
        registerPosition("BASEBALL", "Segunda Base (2B)", List.of("SEGUNDA BASE (2B)", "SEGUNDA BASE 2B", "SEGUNDA BASE", "2B", "SECOND BASE", "INTERMEDISTA"));
        registerPosition("BASEBALL", "Tercera Base (3B)", List.of("TERCERA BASE (3B)", "TERCERA BASE 3B", "TERCERA BASE", "3B", "THIRD BASE", "ANTESALISTA"));
        registerPosition("BASEBALL", "Campocorto (Shortstop)", List.of("CAMPOCORTO (SHORTSTOP)", "CAMPOCORTO SHORTSTOP", "CAMPOCORTO", "CAMPO CORTO", "SHORTSTOP", "SHORT STOP", "PARADOR EN CORTO", "SS"));
        registerPosition("BASEBALL", "Jardinero Izquierdo (LF)", List.of("JARDINERO IZQUIERDO (LF)", "JARDINERO IZQUIERDO LF", "JARDINERO IZQUIERDO", "LEFT FIELDER", "LEFT FIELD", "LF"));
        registerPosition("BASEBALL", "Jardinero Central (CF)", List.of("JARDINERO CENTRAL (CF)", "JARDINERO CENTRAL CF", "JARDINERO CENTRAL", "CENTER FIELDER", "CENTER FIELD", "CF"));
        registerPosition("BASEBALL", "Jardinero Derecho (RF)", List.of("JARDINERO DERECHO (RF)", "JARDINERO DERECHO RF", "JARDINERO DERECHO", "RIGHT FIELDER", "RIGHT FIELD", "RF"));
        registerPosition("BASEBALL", "Bateador Designado / Utility", List.of("BATEADOR DESIGNADO / UTILITY", "BATEADOR DESIGNADO UTILITY", "BATEADOR DESIGNADO", "DESIGNATED HITTER", "DH", "UTILITY", "UTILIDAD", "INFIELDER", "OUTFIELDER"));

        // Waterpolo (6)
        registerPosition("WATER_POLO", "Portero", List.of("PORTERO", "ARQUERO", "GUARDAMETA", "GOALKEEPER", "GK", "POR"));
        registerPosition("WATER_POLO", "Boya (Centro Atacante)", List.of("BOYA (CENTRO ATACANTE)", "BOYA CENTRO ATACANTE", "BOYA", "CENTRO ATACANTE", "CENTER FORWARD", "HOLE SET", "2M"));
        registerPosition("WATER_POLO", "Defensa de Boya (Marcador Central)", List.of("DEFENSA DE BOYA (MARCADOR CENTRAL)", "DEFENSA DE BOYA MARCADOR CENTRAL", "DEFENSA DE BOYA", "MARCADOR DE BOYA", "MARCADOR CENTRAL", "CENTER BACK", "HOLE D"));
        registerPosition("WATER_POLO", "Extremo Derecho", List.of("EXTREMO DERECHO", "EXTREMO_DERECHO", "ALA DERECHO", "RIGHT WING", "RW"));
        registerPosition("WATER_POLO", "Extremo Izquierdo", List.of("EXTREMO IZQUIERDO", "EXTREMO_IZQUIERDO", "ALA IZQUIERDO", "LEFT WING", "LW"));
        registerPosition("WATER_POLO", "Lateral / Armador", List.of("LATERAL / ARMADOR", "LATERAL ARMADOR", "LATERAL", "ARMADOR", "DRIVER", "PERIMETRO", "POINT"));
    }

    private static final Map<String, String> NATIONALITY_MAP = Map.ofEntries(
            Map.entry("VENEZUELA", "Venezuela"),
            Map.entry("VENEZOLANA", "Venezuela"),
            Map.entry("VENEZOLANO", "Venezuela"),
            Map.entry("VEN", "Venezuela"),
            Map.entry("VE", "Venezuela"),
            Map.entry("COLOMBIA", "Colombia"),
            Map.entry("COLOMBIANA", "Colombia"),
            Map.entry("COLOMBIANO", "Colombia"),
            Map.entry("COL", "Colombia"),
            Map.entry("CO", "Colombia"),
            Map.entry("CHILE", "Chile"),
            Map.entry("CHILENA", "Chile"),
            Map.entry("CHILENO", "Chile"),
            Map.entry("CHL", "Chile"),
            Map.entry("CL", "Chile"),
            Map.entry("PERU", "Perú"),
            Map.entry("PERUANA", "Perú"),
            Map.entry("PERUANO", "Perú"),
            Map.entry("PER", "Perú"),
            Map.entry("PE", "Perú"),
            Map.entry("ECUADOR", "Ecuador"),
            Map.entry("ECUATORIANA", "Ecuador"),
            Map.entry("ECUATORIANO", "Ecuador"),
            Map.entry("ECU", "Ecuador"),
            Map.entry("EC", "Ecuador"),
            Map.entry("BOLIVIA", "Bolivia"),
            Map.entry("BOLIVIANA", "Bolivia"),
            Map.entry("BOLIVIANO", "Bolivia"),
            Map.entry("BOL", "Bolivia"),
            Map.entry("BO", "Bolivia"),
            Map.entry("ARGENTINA", "Argentina"),
            Map.entry("ARGENTINO", "Argentina"),
            Map.entry("ARG", "Argentina"),
            Map.entry("BRASIL", "Brasil"),
            Map.entry("BRASILENA", "Brasil"),
            Map.entry("BRASILENO", "Brasil"),
            Map.entry("BRAZIL", "Brasil"),
            Map.entry("URUGUAY", "Uruguay"),
            Map.entry("URUGUAYA", "Uruguay"),
            Map.entry("URUGUAYO", "Uruguay"),
            Map.entry("PARAGUAY", "Paraguay"),
            Map.entry("PARAGUAYA", "Paraguay"),
            Map.entry("PARAGUAYO", "Paraguay"),
            Map.entry("ESPANA", "España"),
            Map.entry("ESPANOLA", "España"),
            Map.entry("ESPANOL", "España"),
            Map.entry("ITALIA", "Italia"),
            Map.entry("ITALIANA", "Italia"),
            Map.entry("ITALIANO", "Italia"),
            Map.entry("PORTUGAL", "Portugal"),
            Map.entry("PORTUGUESA", "Portugal"),
            Map.entry("PORTUGUES", "Portugal"),
            Map.entry("MEXICO", "México"),
            Map.entry("MEXICANA", "México"),
            Map.entry("MEXICANO", "México"),
            Map.entry("PANAMA", "Panamá"),
            Map.entry("PANAMENA", "Panamá"),
            Map.entry("PANAMENO", "Panamá"),
            Map.entry("ESTADOS UNIDOS", "Estados Unidos"),
            Map.entry("USA", "Estados Unidos"),
            Map.entry("EEUU", "Estados Unidos")
    );

    private AthleteFieldNormalizer() {
    }

    private static void registerPosition(String sportCode, String canonical, List<String> aliases) {
        Map<String, String> sportPositionMap = POSITIONS_BY_SPORT_MAP
                .computeIfAbsent(sportCode, ignored -> new HashMap<>());
        Map<String, List<String>> sportFilterGroups = POSITION_FILTER_GROUPS_BY_SPORT
                .computeIfAbsent(sportCode, ignored -> new HashMap<>());

        List<String> upperEquivalents = new ArrayList<>();
        String canonicalUpper = canonical.toUpperCase(Locale.ROOT);
        upperEquivalents.add(canonicalUpper);
        upperEquivalents.add(canonicalUpper.replace(' ', '_'));

        sportPositionMap.put(normalizeKey(canonical), canonical);
        for (String alias : aliases) {
            String upperAlias = alias.toUpperCase(Locale.ROOT);
            if (!upperEquivalents.contains(upperAlias)) {
                upperEquivalents.add(upperAlias);
            }
            String underscoredAlias = upperAlias.replace(' ', '_');
            if (!upperEquivalents.contains(underscoredAlias)) {
                upperEquivalents.add(underscoredAlias);
            }
            // No sobrescribir alias ambiguos (ej. "LATERAL" o "ALA") en el map de parseo único si ya existe, pero sí permitirlo en el grupo de filtro
            sportPositionMap.putIfAbsent(normalizeKey(alias), canonical);
        }
        sportFilterGroups.put(canonical, Collections.unmodifiableList(upperEquivalents));
    }

    /**
     * Normaliza el código de deporte a partir del código canónico o sinónimos en español/inglés.
     * Si la entrada es nula o vacía, retorna el deporte por defecto (FOOTBALL).
     */
    public static String normalizeSportCode(String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) {
            return DEFAULT_SPORT_CODE;
        }
        String mapped = SPORT_CODE_MAP.get(key);
        if (mapped == null) {
            throw new IllegalArgumentException(
                    "Deporte inválido: '" + raw.trim() + "'. Valores permitidos: "
                            + String.join(", ", CANONICAL_SPORT_CODES));
        }
        return mapped;
    }

    /**
     * Retorna la etiqueta de lateralidad adaptada al deporte ("Pierna hábil" o "Perfil hábil").
     */
    public static String getLateralityLabel(String sportCode) {
        String resolvedSport = normalizeSportCode(sportCode);
        return SPORT_LATERALITY_LABELS.getOrDefault(resolvedSport, "Pierna hábil");
    }

    /**
     * Retorna el nombre oficial en español del deporte.
     */
    public static String getSportDisplayName(String sportCode) {
        String resolvedSport = normalizeSportCode(sportCode);
        return SPORT_DISPLAY_NAMES.getOrDefault(resolvedSport, "Fútbol");
    }

    /**
     * Retorna la lista inmutable de posiciones canónicas oficiales para un deporte dado.
     */
    public static List<String> getCanonicalPositionsForSport(String sportCode) {
        String resolvedSport = normalizeSportCode(sportCode);
        return CANONICAL_POSITIONS_BY_SPORT.getOrDefault(resolvedSport, CANONICAL_POSITIONS);
    }

    /**
     * Normaliza una cadena eliminando tildes/diacríticos, convirtiendo guiones bajos en espacios,
     * colapsando espacios múltiples y pasando a mayúsculas.
     */
    public static String normalizeKey(String input) {
        if (input == null) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return withoutAccents
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceAll("\\s+", " ")
                .trim()
                .toUpperCase(Locale.ROOT);
    }

    public static String normalizeGender(String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) {
            return "MALE";
        }
        String mapped = GENDER_MAP.get(key);
        if (mapped == null) {
            throw new IllegalArgumentException(
                    "Género inválido: '" + raw.trim() + "'. Valores permitidos: Masculino, Femenino, MALE o FEMALE");
        }
        return mapped;
    }

    public static String normalizePreferredFoot(String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) {
            return "DERECHO";
        }
        String mapped = FOOT_MAP.get(key);
        if (mapped == null) {
            throw new IllegalArgumentException(
                    "Pie dominante inválido: '" + raw.trim() + "'. Valores permitidos: Derecho, Izquierdo o Ambidiestro");
        }
        return mapped;
    }

    public static String normalizePosition(String raw, boolean required) {
        return normalizePosition(raw, DEFAULT_SPORT_CODE, required);
    }

    public static String normalizePosition(String raw, String sportCode) {
        return normalizePosition(raw, sportCode, false);
    }

    public static String normalizePosition(String raw, String sportCode, boolean required) {
        String resolvedSport = normalizeSportCode(sportCode);
        String key = normalizeKey(raw);
        if (EMPTY_MARKERS.contains(key)) {
            if (required) {
                return null;
            }
            return null;
        }
        Map<String, String> sportPositionMap = POSITIONS_BY_SPORT_MAP
                .getOrDefault(resolvedSport, Collections.emptyMap());
        String mapped = sportPositionMap.get(key);
        if (mapped == null) {
            List<String> allowed = getCanonicalPositionsForSport(resolvedSport);
            throw new IllegalArgumentException(
                    "Posición inválida para " + resolvedSport + ": '" + raw.trim()
                            + "'. Valores permitidos: " + String.join(", ", allowed));
        }
        return mapped;
    }

    public static String normalizeNationality(String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) {
            return "Venezuela";
        }
        String mapped = NATIONALITY_MAP.get(key);
        if (mapped != null) {
            return mapped;
        }
        if (raw.trim().matches(".*\\d.*")) {
            throw new IllegalArgumentException("Nacionalidad inválida: '" + raw.trim() + "'");
        }
        return toTitleCase(raw.trim());
    }

    /**
     * Determina el país de residencia inicial para tutores creados en carga masiva cuando el club no especifica país.
     */
    public static String resolveAuthorizedCountryOrDefault(String normalizedNationality) {
        if (normalizedNationality != null && AUTHORIZED_COUNTRIES.contains(normalizedNationality)) {
            return normalizedNationality;
        }
        return "Venezuela";
    }

    /**
     * Retorna todas las variantes en mayúsculas asociadas al pie dominante solicitado en el filtro del directorio.
     */
    public static List<String> getEquivalentFootFilterValues(String filterFoot) {
        String key = normalizeKey(filterFoot);
        String canonical = FOOT_MAP.get(key);
        if (canonical != null && FOOT_FILTER_GROUPS.containsKey(canonical)) {
            return FOOT_FILTER_GROUPS.get(canonical);
        }
        return List.of(filterFoot.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * Retorna todas las variantes en mayúsculas asociadas a la posición solicitada en el filtro del directorio
     * para el deporte por defecto (FOOTBALL).
     */
    public static List<String> getEquivalentPositionFilterValues(String filterPosition) {
        return getEquivalentPositionFilterValues(filterPosition, DEFAULT_SPORT_CODE);
    }

    /**
     * Retorna todas las variantes en mayúsculas asociadas a la posición solicitada en el filtro del directorio
     * para un deporte específico (o buscando en todos los deportes si {@code sportCode} es nulo/vacío).
     */
    public static List<String> getEquivalentPositionFilterValues(String filterPosition, String sportCode) {
        if (filterPosition == null || filterPosition.isBlank()) {
            return List.of();
        }
        String key = normalizeKey(filterPosition);
        if (sportCode != null && !sportCode.isBlank()) {
            String resolvedSport = normalizeSportCode(sportCode);
            Map<String, String> sportPositionMap = POSITIONS_BY_SPORT_MAP
                    .getOrDefault(resolvedSport, Collections.emptyMap());
            Map<String, List<String>> sportFilterGroups = POSITION_FILTER_GROUPS_BY_SPORT
                    .getOrDefault(resolvedSport, Collections.emptyMap());
            String canonical = sportPositionMap.get(key);
            if (canonical != null && sportFilterGroups.containsKey(canonical)) {
                return sportFilterGroups.get(canonical);
            }
        } else {
            Set<String> aggregated = new LinkedHashSet<>();
            for (String code : CANONICAL_SPORT_CODES) {
                Map<String, String> sportPositionMap = POSITIONS_BY_SPORT_MAP
                        .getOrDefault(code, Collections.emptyMap());
                Map<String, List<String>> sportFilterGroups = POSITION_FILTER_GROUPS_BY_SPORT
                        .getOrDefault(code, Collections.emptyMap());
                String canonical = sportPositionMap.get(key);
                if (canonical != null && sportFilterGroups.containsKey(canonical)) {
                    aggregated.addAll(sportFilterGroups.get(canonical));
                }
            }
            if (!aggregated.isEmpty()) {
                return List.copyOf(aggregated);
            }
        }
        String rawUpper = filterPosition.trim().toUpperCase(Locale.ROOT);
        return List.of(rawUpper, rawUpper.replace('_', ' '), rawUpper.replace(' ', '_'));
    }

    private static String toTitleCase(String input) {
        String[] words = input.trim().toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (!w.isEmpty()) {
                if (i > 0) sb.append(' ');
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return sb.toString();
    }

    /**
     * Valida que la fecha de nacimiento no sea nula, no sea futura ni igual a hoy,
     * y pertenezca al rango de edades formativas permitidas (4 a 21 años).
     */
    public static void validateBirthDateAndFormativeAge(LocalDate birthDate) {
        if (birthDate == null) {
            throw new IllegalArgumentException("La fecha de nacimiento es obligatoria");
        }
        if (!birthDate.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de nacimiento no puede ser futura ni igual a la fecha actual (Fecha recibida: " + birthDate + ")");
        }
        int age = Period.between(birthDate, LocalDate.now()).getYears();
        if (age < MIN_FORMATIVE_AGE) {
            throw new IllegalArgumentException("El atleta debe tener al menos " + MIN_FORMATIVE_AGE + " años de edad (Edad calculada: " + age + " años)");
        }
        if (age > MAX_FORMATIVE_AGE) {
            throw new IllegalArgumentException("El atleta debe pertenecer a categorías formativas de hasta " + MAX_FORMATIVE_AGE + " años (Edad actual: " + age + " años)");
        }
    }

    /**
     * Valida que la fecha de nacimiento no sea nula y sea estrictamente anterior a la fecha actual.
     */
    public static void validateBirthDateInPast(LocalDate birthDate) {
        if (birthDate == null) {
            throw new IllegalArgumentException("La fecha de nacimiento es obligatoria");
        }
        if (!birthDate.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de nacimiento no puede ser futura ni igual a la fecha actual");
        }
    }

    /**
     * Calcula la edad de forma segura y defensiva, garantizando que nunca retorne valores negativos.
     */
    public static int calculateSafeAge(LocalDate birthDate) {
        if (birthDate == null || !birthDate.isBefore(LocalDate.now())) {
            return 0;
        }
        return Math.max(0, Period.between(birthDate, LocalDate.now()).getYears());
    }
}
