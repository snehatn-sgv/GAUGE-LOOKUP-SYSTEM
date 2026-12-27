package com.bliss.gauge.service;

import com.bliss.gauge.dto.GaugeRecord;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GaugeSearchServiceTest {
    @TempDir
    Path temporaryDirectory;

    private GaugeSearchService service;
    private Path workbookPath;

    @BeforeEach
    void setUp() {
        service = new GaugeSearchService();
        workbookPath = temporaryDirectory.resolve("gauges.xlsx");
        ReflectionTestUtils.setField(service, "workbookPath", workbookPath.toString());
        ReflectionTestUtils.setField(service, "certificateDirectory", temporaryDirectory.toString());
    }

    @Test
    void searchesPlugGaugeFromItsMisspelledWorksheetAndReloadsSavedWorkbookChanges() throws IOException {
        writeWorkbook("PLUG GUAGE", "PG-10", "Initial description", null);

        GaugeRecord initial = service.search("PLUG GAUGE", "PG-10", null).get(0);
        assertEquals("Initial description", initial.columns().get(0).value());
        assertEquals("PG-10", initial.columns().get(1).value());

        writeWorkbook("PLUG GUAGE", "PG-10", "Updated description", null);

        GaugeRecord updated = service.search("PLUG GAUGE", "PG-10", null).get(0);
        assertEquals("Updated description", updated.columns().get(0).value());
    }

    @Test
    void acceptsTheCorrectlySpelledPlugWorksheetAlias() throws IOException {
        writeWorkbook("PLUG GAUGE", "PG-20", "Alias sheet record", null);

        GaugeRecord result = service.search("PLUG GAUGE", "PG-20", null).get(0);

        assertEquals("PLUG GAUGE", result.worksheet());
        assertEquals("Alias sheet record", result.columns().get(0).value());
    }

    @Test
    void listsAndSearchesWorksheetsAddedToTheWorkbook() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            for (String name : List.of("PLUG GUAGE", "RING GAUGE", "INSTRUMENTS")) {
                var sheet = workbook.createSheet(name);
                Row header = sheet.createRow(0);
                header.createCell(0).setCellValue("Description of Instrument");
                header.createCell(1).setCellValue("ID NO");
            }
            var instrumentSheet = workbook.getSheet("INSTRUMENTS");
            Row instrument = instrumentSheet.createRow(1);
            instrument.createCell(0).setCellValue("Height master");
            instrument.createCell(1).setCellValue("IM-01");
            try (OutputStream output = Files.newOutputStream(workbookPath)) {
                workbook.write(output);
            }
        }

        assertEquals(List.of("PLUG GUAGE", "RING GAUGE", "INSTRUMENTS"), service.sheetNames());
        GaugeRecord result = service.search("INSTRUMENTS", "IM-01", null).get(0);
        assertEquals("INSTRUMENTS", result.worksheet());
        assertEquals("Height master", result.columns().get(0).value());
    }

    @Test
    void searchesByPartialDescriptionAndReturnsAllMatchingRecords() throws IOException {
        writeWorkbook("RING GAUGE", new String[][]{
                {"RG-70", "Thread plug gauge"},
                {"RG-71", "THREAD ring gauge"},
                {"RG-72", "Plain ring gauge"}
        });

        List<GaugeRecord> results = service.search("RING GAUGE", null, "thread");

        assertEquals(List.of("RG-70", "RG-71"), results.stream().map(GaugeRecord::id).toList());
    }

    @Test
    void combinesIdAndDescriptionFilters() throws IOException {
        writeWorkbook("RING GAUGE", new String[][]{
                {"RG-70", "Thread plug gauge"},
                {"RG-71", "Thread ring gauge"}
        });

        List<GaugeRecord> results = service.search("RING GAUGE", "RG-70", "plug");

        assertEquals(List.of("RG-70"), results.stream().map(GaugeRecord::id).toList());
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.search("RING GAUGE", "RG-70", "ring")
        );
        assertEquals(HttpStatus.NOT_FOUND.value(), exception.getStatusCode().value());
    }

    @Test
    void requiresAtLeastOneSearchCriterion() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.search("RING GAUGE", null, "  ")
        );
        assertEquals(HttpStatus.BAD_REQUEST.value(), exception.getStatusCode().value());
    }

    @Test
    void createsCertificateEndpointForHyperlinkFormula() throws IOException {
        Path certificate = temporaryDirectory.resolve("certificate PG-30.pdf");
        Files.write(certificate, new byte[]{'%'});
        writeWorkbook("RING GAUGE", "RG-30", "Ring record",
                "HYPERLINK(\"" + certificate.toUri() + "\",\"View PDF\")");

        GaugeRecord result = service.search("RING GAUGE", "RG-30", null).get(0);

        assertNotNull(result.certificateUrl());
        assertEquals(certificate, service.certificate("RING GAUGE", "RG-30"));
    }

    @Test
    void findsWebHyperlinkStoredInAnotherCellOnTheMatchingRow() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("RING GAUGE");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("ID NO");
            header.createCell(1).setCellValue("CERTIFICATES");
            header.createCell(2).setCellValue("LINK");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("RG-40");
            data.createCell(1).setCellValue("View PDF");
            var linkCell = data.createCell(2);
            linkCell.setCellValue("Open");
            var hyperlink = workbook.getCreationHelper().createHyperlink(HyperlinkType.URL);
            hyperlink.setAddress("https://example.com/certificates/RG-40.pdf");
            linkCell.setHyperlink(hyperlink);
            try (OutputStream output = Files.newOutputStream(workbookPath)) {
                workbook.write(output);
            }
        }

        GaugeRecord result = service.search("RING GAUGE", "RG-40", null).get(0);

        assertEquals("https://example.com/certificates/RG-40.pdf", result.certificateUrl());
    }

    @Test
    void resolvesHyperlinkFormulaTargetStoredInAnotherCell() throws IOException {
        String url = "https://example.com/certificates/RG-50.pdf";
        writeWorkbook("RING GAUGE", "RG-50", "Ring record",
                "HYPERLINK(A4,\"View PDF\")", url);

        GaugeRecord result = service.search("RING GAUGE", "RG-50", null).get(0);

        assertEquals(url, result.certificateUrl());
    }

    @Test
    void resolvesConcatenatedHyperlinkFormulaTarget() throws IOException {
        Path certificate = temporaryDirectory.resolve("certificate RG-55.pdf");
        Files.write(certificate, new byte[]{'%'});
        writeWorkbook("RING GAUGE", "RG-55", "Ring record",
                "HYPERLINK(\"certificate \"&A4&\".pdf\",\"View PDF\")", "RG-55");

        GaugeRecord result = service.search("RING GAUGE", "RG-55", null).get(0);

        assertNotNull(result.certificateUrl());
        assertEquals(certificate, service.certificate("RING GAUGE", "RG-55"));
    }

    @Test
    void resolvesRelativePdfHyperlinkNextToWorkbook() throws IOException {
        Path certificate = temporaryDirectory.resolve("B1.pdf");
        Files.write(certificate, new byte[]{'%'});
        ReflectionTestUtils.setField(
                service,
                "certificateDirectory",
                temporaryDirectory.resolve("configured-certificate-folder").toString()
        );
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("RING GAUGE");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("ID NO");
            header.createCell(1).setCellValue("CERTIFICATES");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue("RG-60");
            var certificateCell = data.createCell(1);
            certificateCell.setCellValue("View PDF");
            var hyperlink = workbook.getCreationHelper().createHyperlink(HyperlinkType.FILE);
            hyperlink.setAddress("B1.pdf");
            certificateCell.setHyperlink(hyperlink);
            try (OutputStream output = Files.newOutputStream(workbookPath)) {
                workbook.write(output);
            }
        }

        GaugeRecord result = service.search("RING GAUGE", "RG-60", null).get(0);

        assertNotNull(result.certificateUrl());
        assertEquals(certificate, service.certificate("RING GAUGE", "RG-60"));
    }

    private void writeWorkbook(String sheetName, String id, String description, String certificateFormula)
            throws IOException {
        writeWorkbook(sheetName, id, description, certificateFormula, null);
    }

    private void writeWorkbook(String sheetName, String id, String description, String certificateFormula,
                               String formulaTargetCellValue) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(sheetName);
            sheet.createRow(0).createCell(0).setCellValue("Gauge register");
            Row header = sheet.createRow(2);
            header.createCell(1).setCellValue("Description of Instrument");
            header.createCell(2).setCellValue("ID NO");
            header.createCell(3).setCellValue("CERTIFICATES");

            Row data = sheet.createRow(3);
            if (formulaTargetCellValue != null) data.createCell(0).setCellValue(formulaTargetCellValue);
            data.createCell(1).setCellValue(description);
            data.createCell(2).setCellValue(id);
            if (certificateFormula != null) {
                data.createCell(3).setCellFormula(certificateFormula);
            }

            try (OutputStream output = Files.newOutputStream(workbookPath)) {
                workbook.write(output);
            }
        }
    }

    private void writeWorkbook(String sheetName, String[][] records) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet(sheetName);
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("Description of Instrument");
            header.createCell(1).setCellValue("ID NO");
            header.createCell(2).setCellValue("CERTIFICATES");

            for (int index = 0; index < records.length; index++) {
                Row data = sheet.createRow(index + 1);
                data.createCell(0).setCellValue(records[index][1]);
                data.createCell(1).setCellValue(records[index][0]);
            }

            try (OutputStream output = Files.newOutputStream(workbookPath)) {
                workbook.write(output);
            }
        }
    }
}
