package com.talentus.scout.service.bulkimport;

import com.talentus.scout.util.AthleteFieldNormalizer;
import com.talentus.scout.web.dto.bulkimport.BulkImportRowDto;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

@Component
@Slf4j
public class BulkImportParser {

    public static final String[] EXPECTED_HEADERS = {
            "primer_nombre", "segundo_nombre", "primer_apellido", "segundo_apellido",
            "cedula_identidad_atleta", "fecha_nacimiento", "genero", "deporte",
            "posicion_principal", "posicion_secundaria", "pierna_o_perfil_habil",
            "nacionalidad", "altura_cm", "peso_kg", "nombre_completo_tutor",
            "cedula_identidad_tutor", "correo_tutor", "telefono_tutor"
    };

    private static final List<String> REQUIRED_BASE_HEADERS = List.of(
            "primer_nombre", "segundo_nombre", "primer_apellido", "segundo_apellido",
            "cedula_identidad_atleta", "fecha_nacimiento", "genero", "posicion_principal",
            "posicion_secundaria", "nacionalidad", "altura_cm", "peso_kg",
            "nombre_completo_tutor", "cedula_identidad_tutor", "correo_tutor", "telefono_tutor"
    );

    private static final List<String> SPORT_HEADER_ALIASES = List.of(
            "DEPORTE", "DISCIPLINA", "SPORT", "SPORT CODE"
    );

    private static final List<String> LATERALITY_HEADER_ALIASES = List.of(
            "PIERNA O PERFIL HABIL",
            "PIERNA / PERFIL HABIL",
            "PIERNA PERFIL HABIL",
            "PIE DOMINANTE",
            "PIERNA HABIL",
            "PIE HABIL",
            "PERFIL HABIL",
            "MANO HABIL"
    );

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter LATIN_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public List<BulkImportRowDto> parseCsv(InputStream inputStream) throws Exception {
        return parseCsv(inputStream, AthleteFieldNormalizer.DEFAULT_SPORT_CODE);
    }

    public List<BulkImportRowDto> parseCsv(InputStream inputStream, String defaultSportCode) throws Exception {
        String resolvedDefaultSport = resolveDefaultSport(defaultSportCode);
        List<BulkImportRowDto> rows = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(inputStream, StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT
                     .builder()
                     .setHeader()
                     .setSkipHeaderRecord(true)
                     .setIgnoreHeaderCase(true)
                     .setTrim(true)
                     .build()
                     .parse(reader)) {

            List<String> rawHeaders = parser.getHeaderNames();
            Map<String, String> normalizedToOriginal = new HashMap<>();
            for (String h : rawHeaders) {
                String normalized = normalizeHeaderKey(h);
                if (!normalized.isEmpty()) {
                    normalizedToOriginal.putIfAbsent(normalized, h);
                }
            }
            validateHeaders(new ArrayList<>(normalizedToOriginal.keySet()));

            int rowIdx = 1; // 1-indexed for user readability
            for (CSVRecord record : parser) {
                rowIdx++;
                BulkImportRowDto dto = mapCsvRecordToDto(record, normalizedToOriginal, rowIdx, resolvedDefaultSport);
                if (dto != null) {
                    rows.add(dto);
                }
            }
        }
        return rows;
    }

    public List<BulkImportRowDto> parseExcel(InputStream inputStream) throws Exception {
        return parseExcel(inputStream, AthleteFieldNormalizer.DEFAULT_SPORT_CODE);
    }

    public List<BulkImportRowDto> parseExcel(InputStream inputStream, String defaultSportCode) throws Exception {
        String resolvedDefaultSport = resolveDefaultSport(defaultSportCode);
        List<BulkImportRowDto> rows = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalArgumentException("La hoja de cálculo está vacía");
            }

            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw new IllegalArgumentException("No se encontró la fila de encabezados en la hoja de cálculo");
            }

            Map<String, Integer> headerMap = new HashMap<>();
            for (Cell cell : headerRow) {
                String normalized = normalizeHeaderKey(getCellStringValue(cell));
                if (!normalized.isEmpty()) {
                    headerMap.putIfAbsent(normalized, cell.getColumnIndex());
                }
            }

            validateHeaders(new ArrayList<>(headerMap.keySet()));

            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null || isRowEmpty(row)) {
                    continue;
                }
                BulkImportRowDto dto = mapExcelRowToDto(row, headerMap, r + 1, resolvedDefaultSport);
                if (dto != null) {
                    rows.add(dto);
                }
            }
        }
        return rows;
    }

    public List<BulkImportRowDto> parseMatrixData(List<List<Object>> values) {
        return parseMatrixData(values, AthleteFieldNormalizer.DEFAULT_SPORT_CODE);
    }

    public List<BulkImportRowDto> parseMatrixData(List<List<Object>> values, String defaultSportCode) {
        String resolvedDefaultSport = resolveDefaultSport(defaultSportCode);
        List<BulkImportRowDto> rows = new ArrayList<>();
        if (values == null || values.isEmpty()) {
            throw new IllegalArgumentException("No se encontraron datos en la hoja seleccionada");
        }

        List<Object> headerList = values.get(0);
        Map<String, Integer> headerMap = new HashMap<>();
        List<String> headerNames = new ArrayList<>();
        for (int i = 0; i < headerList.size(); i++) {
            String normalized = normalizeHeaderKey(String.valueOf(headerList.get(i)));
            if (!normalized.isEmpty()) {
                headerMap.putIfAbsent(normalized, i);
                headerNames.add(normalized);
            }
        }

        validateHeaders(headerNames);

        for (int r = 1; r < values.size(); r++) {
            List<Object> row = values.get(r);
            if (row == null || row.isEmpty()) {
                continue;
            }
            BulkImportRowDto dto = mapMatrixRowToDto(row, headerMap, r + 1, resolvedDefaultSport);
            if (dto != null) {
                rows.add(dto);
            }
        }
        return rows;
    }

    private String resolveDefaultSport(String defaultSportCode) {
        if (defaultSportCode == null || defaultSportCode.isBlank()) {
            return AthleteFieldNormalizer.DEFAULT_SPORT_CODE;
        }
        return AthleteFieldNormalizer.normalizeSportCode(defaultSportCode);
    }

    private String normalizeHeaderKey(String raw) {
        if (raw == null) {
            return "";
        }
        return AthleteFieldNormalizer.normalizeKey(raw.replace('/', ' '));
    }

    private void validateHeaders(List<String> normalizedFoundHeaders) {
        Set<String> normalizedFound = new HashSet<>(normalizedFoundHeaders);

        List<String> missing = new ArrayList<>();
        for (String expected : REQUIRED_BASE_HEADERS) {
            if (!normalizedFound.contains(normalizeHeaderKey(expected))) {
                missing.add(expected);
            }
        }

        boolean hasLaterality = LATERALITY_HEADER_ALIASES.stream().anyMatch(normalizedFound::contains);
        if (!hasLaterality) {
            missing.add("pierna_o_perfil_habil");
        }

        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "La plantilla no contiene todas las columnas requeridas. Faltan: " + String.join(", ", missing));
        }
    }

    private BulkImportRowDto mapCsvRecordToDto(
            CSVRecord record,
            Map<String, String> normalizedToOriginal,
            int rowNum,
            String defaultSportCode
    ) {
        return buildRowDto(rowNum, defaultSportCode, col -> {
            String orig = normalizedToOriginal.get(normalizeHeaderKey(col));
            return (orig != null && record.isMapped(orig)) ? record.get(orig) : null;
        });
    }

    private BulkImportRowDto mapExcelRowToDto(
            Row row,
            Map<String, Integer> headerMap,
            int rowNum,
            String defaultSportCode
    ) {
        return buildRowDto(rowNum, defaultSportCode, col -> getVal(row, headerMap, col));
    }

    private BulkImportRowDto mapMatrixRowToDto(
            List<Object> row,
            Map<String, Integer> headerMap,
            int rowNum,
            String defaultSportCode
    ) {
        return buildRowDto(rowNum, defaultSportCode, col -> getMatrixVal(row, headerMap, col));
    }

    private BulkImportRowDto buildRowDto(
            int rowNum,
            String defaultSportCode,
            Function<String, String> fieldExtractor
    ) {
        List<String> rowErrors = new ArrayList<>();

        String rawBirthDate = clean(fieldExtractor.apply("fecha_nacimiento"));
        LocalDate parsedBirthDate = parseDate(rawBirthDate);
        if (rawBirthDate != null && parsedBirthDate == null) {
            rowErrors.add("Formato de fecha inválido en 'fecha_nacimiento': '" + rawBirthDate + "' (use AAAA-MM-DD o DD/MM/AAAA)");
        } else if (parsedBirthDate != null) {
            try {
                AthleteFieldNormalizer.validateBirthDateAndFormativeAge(parsedBirthDate);
            } catch (IllegalArgumentException ex) {
                rowErrors.add(ex.getMessage());
            }
        }

        String rawSport = extractFirstPresent(fieldExtractor, SPORT_HEADER_ALIASES);
        String resolvedSportCode = defaultSportCode;
        boolean sportValid = true;
        if (rawSport != null) {
            try {
                resolvedSportCode = AthleteFieldNormalizer.normalizeSportCode(rawSport);
            } catch (IllegalArgumentException ex) {
                sportValid = false;
                rowErrors.add("Fila " + rowNum + ": " + ex.getMessage());
            }
        }

        final String sportForPosition = resolvedSportCode;
        String rawPrimaryPos = clean(fieldExtractor.apply("posicion_principal"));
        String rawSecondaryPos = clean(fieldExtractor.apply("posicion_secundaria"));
        String rawLaterality = extractFirstPresent(fieldExtractor, LATERALITY_HEADER_ALIASES);

        String genero = normalizeSafely(() -> AthleteFieldNormalizer.normalizeGender(clean(fieldExtractor.apply("genero"))), "MALE", rowErrors);
        String posicionPrincipal = null;
        String posicionSecundaria = null;
        if (sportValid) {
            posicionPrincipal = normalizePositionForRow(rawPrimaryPos, sportForPosition, true, rowNum, rowErrors);
            posicionSecundaria = normalizePositionForRow(rawSecondaryPos, sportForPosition, false, rowNum, rowErrors);
        }
        String pieDominante = normalizeSafely(() -> AthleteFieldNormalizer.normalizePreferredFoot(rawLaterality), "DERECHO", rowErrors);
        String nacionalidad = normalizeSafely(() -> AthleteFieldNormalizer.normalizeNationality(clean(fieldExtractor.apply("nacionalidad"))), "Venezuela", rowErrors);

        Map<String, Object> sportAttributes = null;
        if (sportValid && AthleteFieldNormalizer.isTennisSport(resolvedSportCode)) {
            Map<String, Object> rawTennisAttrs = new HashMap<>();
            putIfPresent(rawTennisAttrs, "backhandType", clean(fieldExtractor.apply("tipo_reves")));
            putIfPresent(rawTennisAttrs, "preferredSurface", clean(fieldExtractor.apply("superficie_favorita")));
            putIfPresent(rawTennisAttrs, "utrRanking", clean(fieldExtractor.apply("ranking_utr")));
            putIfPresent(rawTennisAttrs, "federationRanking", clean(fieldExtractor.apply("ranking_federativo")));
            putIfPresent(rawTennisAttrs, "playModality", clean(fieldExtractor.apply("modalidad_juego")));
            putIfPresent(rawTennisAttrs, "playStyle", clean(fieldExtractor.apply("estilo_juego")));
            if (!rawTennisAttrs.isEmpty()) {
                try {
                    sportAttributes = AthleteFieldNormalizer.normalizeSportAttributes(resolvedSportCode, rawTennisAttrs);
                } catch (IllegalArgumentException ex) {
                    rowErrors.add("Fila " + rowNum + ": " + ex.getMessage());
                }
            }
        }

        return BulkImportRowDto.builder()
                .rowNumber(rowNum)
                .primerNombre(clean(fieldExtractor.apply("primer_nombre")))
                .segundoNombre(clean(fieldExtractor.apply("segundo_nombre")))
                .primerApellido(clean(fieldExtractor.apply("primer_apellido")))
                .segundoApellido(clean(fieldExtractor.apply("segundo_apellido")))
                .cedulaIdentidadAtleta(clean(fieldExtractor.apply("cedula_identidad_atleta")))
                .fechaNacimiento(parsedBirthDate)
                .genero(genero)
                .sportCode(resolvedSportCode)
                .posicionPrincipal(posicionPrincipal)
                .posicionSecundaria(posicionSecundaria)
                .pieDominante(pieDominante)
                .sportAttributes(sportAttributes)
                .nacionalidad(nacionalidad)
                .alturaCm(parseBigDecimal(clean(fieldExtractor.apply("altura_cm"))))
                .pesoKg(parseBigDecimal(clean(fieldExtractor.apply("peso_kg"))))
                .nombreCompletoTutor(clean(fieldExtractor.apply("nombre_completo_tutor")))
                .cedulaIdentidadTutor(clean(fieldExtractor.apply("cedula_identidad_tutor")))
                .correoTutor(clean(fieldExtractor.apply("correo_tutor")))
                .telefonoTutor(clean(fieldExtractor.apply("telefono_tutor")))
                .validationError(rowErrors.isEmpty() ? null : String.join("; ", rowErrors))
                .build();
    }

    private String normalizePositionForRow(
            String rawPosition,
            String sportCode,
            boolean required,
            int rowNum,
            List<String> rowErrors
    ) {
        try {
            return AthleteFieldNormalizer.normalizePosition(rawPosition, sportCode, required);
        } catch (IllegalArgumentException ex) {
            String sportName = AthleteFieldNormalizer.getSportDisplayName(sportCode);
            rowErrors.add("Fila " + rowNum + ": la posición '" + rawPosition + "' no es válida para " + sportName);
            return null;
        }
    }

    private void putIfPresent(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }

    private String extractFirstPresent(Function<String, String> fieldExtractor, List<String> aliases) {
        for (String alias : aliases) {
            String val = clean(fieldExtractor.apply(alias));
            if (val != null) {
                return val;
            }
        }
        return null;
    }

    private String normalizeSafely(Supplier<String> normalizer, String fallback, List<String> errors) {
        try {
            return normalizer.get();
        } catch (IllegalArgumentException ex) {
            errors.add(ex.getMessage());
            return fallback;
        }
    }

    private String getVal(Row row, Map<String, Integer> headerMap, String colName) {
        Integer idx = headerMap.get(normalizeHeaderKey(colName));
        if (idx == null) return null;
        Cell cell = row.getCell(idx);
        return getCellStringValue(cell);
    }

    private String getMatrixVal(List<Object> row, Map<String, Integer> headerMap, String colName) {
        Integer idx = headerMap.get(normalizeHeaderKey(colName));
        if (idx == null || idx >= row.size()) return null;
        Object val = row.get(idx);
        return val != null ? String.valueOf(val).trim() : null;
    }

    private String getCellStringValue(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    Date d = cell.getDateCellValue();
                    yield d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().format(ISO_DATE);
                } else {
                    double num = cell.getNumericCellValue();
                    if (num == Math.floor(num)) {
                        yield String.valueOf((long) num);
                    } else {
                        yield String.valueOf(num);
                    }
                }
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue();
                } catch (Exception e) {
                    yield String.valueOf(cell.getNumericCellValue());
                }
            }
            default -> "";
        };
    }

    private boolean isRowEmpty(Row row) {
        for (int c = row.getFirstCellNum(); c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() != CellType.BLANK && !getCellStringValue(cell).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private String clean(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private LocalDate parseDate(String val) {
        if (val == null || val.isBlank()) return null;
        val = val.trim();
        try {
            return LocalDate.parse(val, ISO_DATE);
        } catch (Exception ignored) {
            try {
                return LocalDate.parse(val, LATIN_DATE);
            } catch (Exception e) {
                log.warn("Formato de fecha inválido para: {}", val);
                return null;
            }
        }
    }

    private BigDecimal parseBigDecimal(String val) {
        if (val == null || val.isBlank()) return null;
        try {
            return new BigDecimal(val.trim().replace(",", "."));
        } catch (Exception e) {
            return null;
        }
    }
}
