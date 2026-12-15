package com.talentus.scout.service.bulkimport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.repository.BulkImportJobRepository;
import com.talentus.scout.repository.ClubOrganizationRepository;
import com.talentus.scout.repository.ScoutProfileRepository;
import com.talentus.scout.repository.UserRepository;
import com.talentus.scout.web.dto.bulkimport.BulkImportRowDto;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class BulkImportServiceTemplateTest {

    private BulkImportParser parser;
    private BulkImportService service;

    @BeforeEach
    void setUp() {
        parser = new BulkImportParser();
        service = new BulkImportService(
                mock(BulkImportJobRepository.class),
                mock(UserRepository.class),
                mock(ScoutProfileRepository.class),
                mock(ClubOrganizationRepository.class),
                parser,
                mock(GoogleSheetsService.class),
                mock(BulkImportProcessor.class),
                new ObjectMapper()
        );
    }

    @Test
    void testExcelTemplateContainsDropdownValidationsAndRoundTripsThroughParser() throws Exception {
        byte[] xlsxBytes = service.downloadTemplate("xlsx");
        assertNotNull(xlsxBytes);
        assertTrue(xlsxBytes.length > 0);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsxBytes))) {
            Sheet sheet = wb.getSheetAt(0);
            List<? extends DataValidation> validations = sheet.getDataValidations();
            assertEquals(7, validations.size(), "Debe incluir 7 validaciones de datos (fecha_nacimiento prompt y 6 listas desplegables)");
            assertEquals("deporte", sheet.getRow(0).getCell(7).getStringCellValue());
            assertEquals("pierna_o_perfil_habil", sheet.getRow(0).getCell(10).getStringCellValue());
        }

        List<BulkImportRowDto> parsed = parser.parseExcel(new ByteArrayInputStream(xlsxBytes));
        assertEquals(1, parsed.size());
        BulkImportRowDto example = parsed.get(0);
        assertNull(example.getValidationError());
        assertEquals("FOOTBALL", example.getSportCode());
        assertEquals("MALE", example.getGenero());
        assertEquals("Portero", example.getPosicionPrincipal());
        assertEquals("Defensa Central", example.getPosicionSecundaria());
        assertEquals("DERECHO", example.getPieDominante());
        assertEquals("Venezuela", example.getNacionalidad());
    }

    @Test
    void testExcelTemplateForBaseballAndVolleyballContainsSportSpecificDropdowns() throws Exception {
        byte[] baseballBytes = service.downloadTemplate("xlsx", "BASEBALL");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(baseballBytes))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals("Béisbol", sheet.getRow(1).getCell(7).getStringCellValue());
            assertEquals("Lanzador (Pitcher)", sheet.getRow(1).getCell(8).getStringCellValue());
            boolean hasBaseballPositions = sheet.getDataValidations().stream()
                    .anyMatch(v -> v.getValidationConstraint().getExplicitListValues() != null
                            && List.of(v.getValidationConstraint().getExplicitListValues()).contains("Campocorto (Shortstop)"));
            assertTrue(hasBaseballPositions, "La plantilla de Béisbol debe incluir sus posiciones oficiales en DataValidation");
        }

        List<BulkImportRowDto> parsedBaseball = parser.parseExcel(new ByteArrayInputStream(baseballBytes));
        assertEquals(1, parsedBaseball.size());
        assertNull(parsedBaseball.get(0).getValidationError());
        assertEquals("BASEBALL", parsedBaseball.get(0).getSportCode());

        byte[] volleyBytes = service.downloadTemplate("xlsx", "VOLLEYBALL");
        List<BulkImportRowDto> parsedVolley = parser.parseExcel(new ByteArrayInputStream(volleyBytes));
        assertEquals(1, parsedVolley.size());
        assertNull(parsedVolley.get(0).getValidationError());
        assertEquals("VOLLEYBALL", parsedVolley.get(0).getSportCode());
        assertEquals("Levantador (Armador)", parsedVolley.get(0).getPosicionPrincipal());
    }

    @Test
    void testCsvTemplateRoundTripsThroughParser() throws Exception {
        byte[] csvBytes = service.downloadTemplate("csv");
        List<BulkImportRowDto> parsed = parser.parseCsv(new ByteArrayInputStream(csvBytes));
        assertEquals(1, parsed.size());
        BulkImportRowDto example = parsed.get(0);
        assertNull(example.getValidationError());
        assertEquals("FOOTBALL", example.getSportCode());
        assertEquals("MALE", example.getGenero());
        assertEquals("Portero", example.getPosicionPrincipal());
        assertEquals("Defensa Central", example.getPosicionSecundaria());
        assertEquals("DERECHO", example.getPieDominante());
        assertEquals("Venezuela", example.getNacionalidad());
    }
}
