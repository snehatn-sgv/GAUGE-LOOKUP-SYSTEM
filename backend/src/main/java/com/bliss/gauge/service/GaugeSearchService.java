package com.bliss.gauge.service;

import com.bliss.gauge.dto.GaugeColumn;
import com.bliss.gauge.dto.GaugeRecord;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class GaugeSearchService {
    private static final String PLUG_TYPE = "PLUG GAUGE";
    private static final String PLUG_SHEET = "PLUG GUAGE";
    private static final String RING_TYPE = "RING GAUGE";
    private static final String RING_SHEET = "RING GAUGE";
    private static final Pattern FORMULA_STRING = Pattern.compile("\"((?:[^\"]|\"\")*)\"");
    private static final Pattern FORMULA_CELL_REFERENCE = Pattern.compile(
            "(?i)HYPERLINK\\s*\\(\\s*\\$?([A-Z]{1,3})\\$?(\\d+)"
    );
    private static final Pattern FORMULA_CONCATENATED_HYPERLINK = Pattern.compile(
            "(?i)HYPERLINK\\s*\\(\\s*\"((?:[^\"]|\"\")*)\"\\s*&\\s*\\$?([A-Z]{1,3})\\$?(\\d+)" +
                    "\\s*&\\s*\"((?:[^\"]|\"\")*)\""
    );

    @Value("${gauge.excel.path}")
    private String workbookPath;

    @Value("${gauge.certificates.path}")
    private String certificateDirectory;

    public List<String> sheetNames() {
        Path path = Path.of(workbookPath);
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The configured Excel workbook is missing or unreadable.");
        }

        try (OPCPackage packageFile = OPCPackage.open(path.toFile(), PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(packageFile);
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            List<String> names = new ArrayList<>();
            while (sheets.hasNext()) {
                try (InputStream ignored = sheets.next()) {
                    names.add(sheets.getSheetName());
                }
            }
            return names;
        } catch (IOException | OpenXML4JException exception) {
            throw workbookReadError(exception);
        }
    }

    public List<GaugeRecord> search(String requestedType, String requestedId, String requestedDescription) {
        GaugeType type = resolveType(requestedType);
        String id = requestedId == null ? "" : requestedId.trim();
        String description = requestedDescription == null ? "" : requestedDescription.trim();
        if (id.isEmpty() && description.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter an ID number or instrument description.");
        }

        try (Workbook workbook = openWorkbook()) {
            Sheet sheet = getSheet(workbook, type.sheetName());
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            SheetHeaders headers = findHeaders(sheet, formatter, evaluator);
            int descriptionColumn = description.isEmpty() ? -1 : findDescriptionColumn(headers);
            List<GaugeRecord> matches = new ArrayList<>();
            String normalizedDescription = description.toLowerCase(Locale.ROOT);

            for (int rowIndex = headers.headerRow() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;

                Cell idCell = row.getCell(headers.idColumn(), Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                String recordId = cellValue(idCell, formatter, evaluator).trim();
                if (recordId.isEmpty() || (!id.isEmpty() && !recordId.equalsIgnoreCase(id))) continue;

                if (descriptionColumn >= 0) {
                    Cell descriptionCell = row.getCell(descriptionColumn, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String recordDescription = cellValue(descriptionCell, formatter, evaluator)
                            .toLowerCase(Locale.ROOT);
                    if (!recordDescription.contains(normalizedDescription)) continue;
                }

                matches.add(createRecord(type, sheet, headers, row, recordId, formatter, evaluator));
                if (!id.isEmpty()) break;
            }

            if (matches.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No gauge records matched the supplied search criteria.");
            }
            return matches;
        } catch (IOException | EncryptedDocumentException exception) {
            throw workbookReadError(exception);
        }
    }

    private GaugeRecord createRecord(
            GaugeType type,
            Sheet sheet,
            SheetHeaders headers,
            Row row,
            String id,
            DataFormatter formatter,
            FormulaEvaluator evaluator
    ) {
        List<GaugeColumn> columns = new ArrayList<>();
        for (int index = 0; index < headers.names().size(); index++) {
            Cell cell = row.getCell(headers.firstColumn() + index, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            columns.add(new GaugeColumn(headers.names().get(index), cellValue(cell, formatter, evaluator)));
        }
        String certificateReference = certificateReference(headers, row, formatter, evaluator);
        String certificateUrl = certificateUrl(type, id, certificateReference);
        String certificateMessage = certificateUrl == null
                ? hasCertificateColumn(headers)
                    ? "No PDF link was found in this row's CERTIFICATES cell."
                    : "This worksheet has no CERTIFICATES column."
                : null;
        return new GaugeRecord(type.label(), id, sheet.getSheetName(), columns, certificateUrl, certificateMessage);
    }

    public Path certificate(String requestedType, String requestedId) {
        GaugeType type = resolveType(requestedType);
        String id = requestedId.trim();
        if (id.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID number must not be blank.");
        }
        try (Workbook workbook = openWorkbook()) {
            Sheet sheet = getSheet(workbook, type.sheetName());
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            SheetHeaders headers = findHeaders(sheet, formatter, evaluator);
            Row match = findMatchingRow(sheet, headers, id, formatter, evaluator);
            if (match == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No gauge record was found for the supplied ID.");
            }
            String reference = certificateReference(headers, match, formatter, evaluator);
            if (reference == null || reference.isBlank()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No PDF certificate is linked to this gauge record.");
            }
            if (isWebUrl(reference)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This certificate is hosted externally and cannot be served by the local file endpoint.");
            }
            return resolveCertificatePath(reference);
        } catch (IOException | EncryptedDocumentException exception) {
            throw workbookReadError(exception);
        }
    }

    public WorkbookStatus workbookStatus() {
        Path path = Path.of(workbookPath);
        boolean available = Files.isRegularFile(path) && Files.isReadable(path);
        Long lastModified = null;
        if (available) {
            try {
                lastModified = Files.getLastModifiedTime(path).toMillis();
            } catch (IOException exception) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Could not read the workbook's last-modified time.", exception);
            }
        }
        return new WorkbookStatus(available, path.getFileName().toString(), lastModified);
    }

    private Workbook openWorkbook() throws IOException {
        Path path = Path.of(workbookPath);
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The configured Excel workbook is missing or unreadable.");
        }
        try (InputStream input = Files.newInputStream(path)) {
            return WorkbookFactory.create(input);
        }
    }

    private Sheet getSheet(Workbook workbook, String sheetName) {
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null && PLUG_SHEET.equals(sheetName)) {
            sheet = workbook.getSheet("PLUG GAUGE");
        }
        if (sheet == null) {
            for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
                Sheet candidate = workbook.getSheetAt(index);
                if (normalizeHeader(candidate.getSheetName()).equals(normalizeHeader(sheetName))) {
                    sheet = candidate;
                    break;
                }
            }
        }
        if (sheet == null) {
            String alternateName = PLUG_SHEET.equals(sheetName) ? " or 'PLUG GAUGE'" : "";
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Worksheet '" + sheetName + "'" + alternateName + " is missing from the workbook.");
        }
        return sheet;
    }

    private SheetHeaders findHeaders(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (Row row : sheet) {
            int first = Math.max(row.getFirstCellNum(), 0);
            int last = row.getLastCellNum();
            int idColumn = -1;
            List<String> names = new ArrayList<>();
            for (int columnIndex = first; columnIndex < last; columnIndex++) {
                Cell cell = row.getCell(columnIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                String name = cellValue(cell, formatter, evaluator).trim();
                if (isIdHeader(name)) {
                    idColumn = columnIndex;
                }
                names.add(name.isBlank() ? "Column " + (columnIndex + 1) : name);
            }
            if (idColumn >= 0) {
                return new SheetHeaders(row.getRowNum(), first, idColumn, names);
            }
        }
        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Could not find an 'ID NO' header in worksheet '" + sheet.getSheetName() + "'.");
    }

    private Row findMatchingRow(Sheet sheet, SheetHeaders headers, String id, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int rowIndex = headers.headerRow() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null) continue;
            Cell idCell = row.getCell(headers.idColumn(), Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            if (cellValue(idCell, formatter, evaluator).trim().equalsIgnoreCase(id)) {
                return row;
            }
        }
        return null;
    }

    private String certificateUrl(GaugeType type, String id, String reference) {
        if (reference == null || reference.isBlank()) return null;
        if (isWebUrl(reference)) return reference;
        if (!isPdfReference(reference)) return null;
        return UriComponentsBuilder.fromPath("/api/gauges/certificate")
                .queryParam("type", type.label())
                .queryParam("id", id)
                .build()
                .encode()
                .toUriString();
    }

    private String certificateReference(SheetHeaders headers, Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int index = 0; index < headers.names().size(); index++) {
            if (!normalizeHeader(headers.names().get(index)).contains("CERTIFICATE")) continue;
            Cell cell = row.getCell(headers.firstColumn() + index, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            String reference = cellReference(cell, formatter, evaluator);
            if (reference != null) return reference;
        }

        for (Cell cell : row) {
            String reference = cellReference(cell, formatter, evaluator);
            if (reference != null) return reference;
        }
        return null;
    }

    private String cellReference(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) return null;
        Hyperlink hyperlink = cell.getHyperlink();
        if (hyperlink != null && hyperlink.getAddress() != null && !hyperlink.getAddress().isBlank()) {
            String address = hyperlink.getAddress().trim();
            if (isWebUrl(address) || isPdfReference(address)) return address;
        }

        if (cell.getCellType() == CellType.FORMULA) {
            String formula = cell.getCellFormula();
            Matcher concatenatedTarget = FORMULA_CONCATENATED_HYPERLINK.matcher(formula);
            if (concatenatedTarget.find()) {
                String prefix = concatenatedTarget.group(1).replace("\"\"", "\"");
                int column = columnIndex(concatenatedTarget.group(2));
                int rowIndex = Integer.parseInt(concatenatedTarget.group(3)) - 1;
                Row targetRow = cell.getSheet().getRow(rowIndex);
                if (targetRow != null) {
                    Cell targetCell = targetRow.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String value = cellValue(targetCell, formatter, evaluator).trim();
                    String suffix = concatenatedTarget.group(4).replace("\"\"", "\"");
                    String target = prefix + value + suffix;
                    if (isWebUrl(target) || isPdfReference(target)) return target;
                }
            }

            Matcher literalTarget = FORMULA_STRING.matcher(formula);
            if (literalTarget.find()) {
                String target = literalTarget.group(1).replace("\"\"", "\"").trim();
                if (isWebUrl(target) || isPdfReference(target)) return target;
            }

            Matcher cellTarget = FORMULA_CELL_REFERENCE.matcher(formula);
            if (cellTarget.find()) {
                int column = columnIndex(cellTarget.group(1));
                int rowIndex = Integer.parseInt(cellTarget.group(2)) - 1;
                Row targetRow = cell.getSheet().getRow(rowIndex);
                if (targetRow != null) {
                    Cell targetCell = targetRow.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String target = cellValue(targetCell, formatter, evaluator).trim();
                    if (isWebUrl(target) || isPdfReference(target)) return target;
                }
            }
        }

        String value = cellValue(cell, formatter, evaluator).trim();
        return isWebUrl(value) || isPdfReference(value) ? value : null;
    }

    private int columnIndex(String columnLetters) {
        int result = 0;
        for (char letter : columnLetters.toUpperCase(Locale.ROOT).toCharArray()) {
            result = result * 26 + (letter - 'A' + 1);
        }
        return result - 1;
    }

    private boolean hasCertificateColumn(SheetHeaders headers) {
        return headers.names().stream().anyMatch(name -> normalizeHeader(name).contains("CERTIFICATE"));
    }

    private int findDescriptionColumn(SheetHeaders headers) {
        for (int index = 0; index < headers.names().size(); index++) {
            String normalized = normalizeHeader(headers.names().get(index));
            if (normalized.equals("DESCRIPTIONOFINSTRUMENT") || normalized.equals("DESCRIPTION")) {
                return headers.firstColumn() + index;
            }
        }
        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Could not find a 'Description of Instrument' header in worksheet.");
    }

    private Path resolveCertificatePath(String reference) {
        Path certificateRoot = Path.of(certificateDirectory).toAbsolutePath().normalize();
        Path workbookDirectory = Path.of(workbookPath).toAbsolutePath().normalize().getParent();
        List<Path> candidates = new ArrayList<>();
        try {
            if (reference.startsWith("file:")) {
                candidates.add(Path.of(URI.create(reference)));
            } else {
                Path raw = Path.of(reference);
                if (raw.isAbsolute()) {
                    candidates.add(raw);
                } else {
                    candidates.add(workbookDirectory.resolve(raw));
                    candidates.add(certificateRoot.resolve(raw));
                }
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The certificate path in the workbook is invalid.");
        }

        boolean hasAllowedPath = false;
        for (Path candidate : candidates) {
            Path normalized = candidate.toAbsolutePath().normalize();
            boolean insideWorkbookDirectory = workbookDirectory != null && normalized.startsWith(workbookDirectory);
            boolean insideCertificateDirectory = normalized.startsWith(certificateRoot);
            if (!insideWorkbookDirectory && !insideCertificateDirectory) continue;
            hasAllowedPath = true;
            if (isPdfReference(normalized.toString()) &&
                    Files.isRegularFile(normalized) && Files.isReadable(normalized)) {
                return normalized;
            }
        }
        if (!hasAllowedPath) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The certificate path is outside the configured certificate directory.");
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The linked PDF certificate file could not be found.");
    }

    private String cellValue(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        return cell == null ? "" : formatter.formatCellValue(cell, evaluator);
    }

    private String normalizeHeader(String header) {
        return header.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private boolean isIdHeader(String header) {
        String normalized = normalizeHeader(header);
        return normalized.equals("IDNO") || normalized.equals("IDNUMBER");
    }

    private boolean isPdfReference(String reference) {
        String normalized = reference.toLowerCase(Locale.ROOT);
        int suffixIndex = normalized.length();
        int queryIndex = normalized.indexOf('?');
        int fragmentIndex = normalized.indexOf('#');
        if (queryIndex >= 0) suffixIndex = Math.min(suffixIndex, queryIndex);
        if (fragmentIndex >= 0) suffixIndex = Math.min(suffixIndex, fragmentIndex);
        return normalized.substring(0, suffixIndex).endsWith(".pdf");
    }

    private boolean isWebUrl(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return normalized.startsWith("https://") || normalized.startsWith("http://");
    }

    private ResponseStatusException workbookReadError(Exception exception) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "The configured workbook is not a readable Excel file.", exception);
    }

    private GaugeType resolveType(String requestedType) {
        if (requestedType == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gauge type is required.");
        }
        return switch (requestedType.trim().toUpperCase(Locale.ROOT)) {
            case PLUG_TYPE, PLUG_SHEET -> new GaugeType(PLUG_TYPE, PLUG_SHEET);
            case RING_TYPE -> new GaugeType(RING_TYPE, RING_SHEET);
            default -> new GaugeType(requestedType.trim(), requestedType.trim());
        };
    }

    private record GaugeType(String label, String sheetName) {}

    private record SheetHeaders(int headerRow, int firstColumn, int idColumn, List<String> names) {}

    public record WorkbookStatus(boolean available, String workbookName, Long lastModified) {}
}
