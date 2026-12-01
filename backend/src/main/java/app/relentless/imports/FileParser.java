package app.relentless.imports;

import app.relentless.common.web.Problems;
import app.relentless.progress.ProgressReporter;
import app.relentless.progress.ProgressStage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;

/**
 * Reads an uploaded file into sheets of rows, in memory (FR-BACK-06). The file itself is never
 * stored: only the rows are kept.
 *
 * <ul>
 *   <li>CSV: comma, semicolon or tab separated, UTF-8 or Windows-1252.
 *   <li>XLSX: every sheet, with dates as {@code YYYY-MM-DD} and numbers as plain numbers.
 *   <li>Text, such as diary notes or a chat export: each passage that starts with a date becomes one
 *       row of date and notes, with the same day's passages joined.
 * </ul>
 */
final class FileParser {

    static final int MAX_ROWS = 20_000;
    static final int MAX_COLUMNS = 200;
    static final int MAX_CELL = 10_000;
    static final int MAX_PASSAGE = 8_000;
    static final String DATE = "Date";
    static final String NOTES = "Notes";

    private FileParser() {}

    /**
     * A sheet of the file.
     *
     * @param gymGrid it looks like a gym-block grid (week by session), which Train imports
     */
    record ParsedSheet(String name, List<String> headers, List<List<String>> rows, boolean gymGrid) {}

    record Parsed(ImportKind kind, List<ParsedSheet> sheets, List<String> notes) {}

    /** The kind of file, from its name and its first bytes. */
    static ImportKind kind(String fileName, byte[] content) {
        String name = fileName.toLowerCase(Locale.ROOT);
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        boolean zip =
                content.length > 4 && content[0] == 'P' && content[1] == 'K' && content[2] == 3 && content[3] == 4;
        return switch (extension) {
            case "csv", "tsv" -> ImportKind.CSV;
            case "xlsx" -> {
                if (!zip) {
                    throw unsupported("That file isn't a readable XLSX workbook.");
                }
                yield ImportKind.XLSX;
            }
            case "txt", "text", "md" -> ImportKind.TEXT;
            case "xls" ->
                throw unsupported("Old .xls workbooks can't be read. Save it as .xlsx or .csv and try again.");
            default ->
                throw unsupported("Upload a CSV, an XLSX workbook, or a text file such as notes or a chat export.");
        };
    }

    static Parsed parse(ImportKind kind, byte[] content) {
        return parse(kind, content, ProgressReporter.NONE);
    }

    /** Parses the file, saying which sheet it's reading (NFR-UX-11). */
    static Parsed parse(ImportKind kind, byte[] content, ProgressReporter progress) {
        return switch (kind) {
            case CSV -> {
                List<List<String>> grid = csv(decode(content));
                yield new Parsed(kind, List.of(table("Data", grid)), List.of());
            }
            case XLSX -> xlsx(content, progress);
            case TEXT -> text(strictUtf8(content));
        };
    }

    // --- CSV ---

    static List<List<String>> csv(String text) {
        char delimiter = delimiter(text);
        List<List<String>> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else if (cell.length() < MAX_CELL) {
                    cell.append(c);
                }
            } else if (c == '"' && cell.toString().isBlank()) {
                cell.setLength(0);
                quoted = true;
            } else if (c == delimiter) {
                addCell(row, cell);
            } else if (c == '\n') {
                addCell(row, cell);
                addRow(out, row);
                row = new ArrayList<>();
            } else if (c != '\r' && cell.length() < MAX_CELL) {
                cell.append(c);
            }
        }
        addCell(row, cell);
        addRow(out, row);
        return out;
    }

    private static void addCell(List<String> row, StringBuilder cell) {
        if (row.size() < MAX_COLUMNS) {
            row.add(cell.toString().strip());
        }
        cell.setLength(0);
    }

    private static void addRow(List<List<String>> out, List<String> row) {
        if (row.stream().anyMatch(c -> !c.isEmpty())) {
            if (out.size() > MAX_ROWS) {
                throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A file can hold at most " + MAX_ROWS + " rows.");
            }
            out.add(row);
        }
    }

    private static char delimiter(String text) {
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        char best = ',';
        long most = first.chars().filter(c -> c == ',').count();
        for (char candidate : new char[] {';', '\t'}) {
            long count = first.chars().filter(c -> c == candidate).count();
            if (count > most) {
                best = candidate;
                most = count;
            }
        }
        return best;
    }

    // --- XLSX ---

    private static Parsed xlsx(byte[] content, ProgressReporter progress) {
        List<ParsedSheet> sheets = new ArrayList<>();
        int total = 0;
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            progress.stage(ProgressStage.READING_FILE, workbook.getNumberOfSheets());
            for (Sheet sheet : workbook) {
                progress.advance(sheets.size(), sheet.getSheetName());
                List<List<String>> grid = new ArrayList<>();
                for (Row row : sheet) {
                    List<String> cells = new ArrayList<>();
                    int last = Math.min(row.getLastCellNum(), MAX_COLUMNS);
                    for (int c = 0; c < last; c++) {
                        cells.add(cell(row.getCell(c)));
                    }
                    if (cells.stream().anyMatch(v -> !v.isEmpty())) {
                        if (++total > MAX_ROWS) {
                            throw Problems.of(
                                    HttpStatus.CONTENT_TOO_LARGE, "A file can hold at most " + MAX_ROWS + " rows.");
                        }
                        grid.add(cells);
                    }
                }
                sheets.add(table(sheet.getSheetName(), grid));
            }
            progress.advance(sheets.size());
        } catch (IOException | RuntimeException e) {
            if (e instanceof org.springframework.web.ErrorResponseException problem) {
                throw problem;
            }
            throw unsupported("That file isn't a readable XLSX workbook.");
        }
        if (sheets.isEmpty()) {
            throw Problems.badRequest("That workbook has no sheets.");
        }
        return new Parsed(ImportKind.XLSX, sheets, List.of());
    }

    private static String cell(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        String value = switch (type) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toLocalDate().toString();
                }
                yield BigDecimal.valueOf(cell.getNumericCellValue())
                        .stripTrailingZeros()
                        .toPlainString();
            }
            case BOOLEAN -> cell.getBooleanCellValue() ? "TRUE" : "FALSE";
            default -> "";
        };
        value = value.strip();
        return value.length() > MAX_CELL ? value.substring(0, MAX_CELL) : value;
    }

    // --- Tables ---

    /** Finds the header row (the first with a date column, else the first row) and the rows under it. */
    static ParsedSheet table(String name, List<List<String>> grid) {
        if (Headers.gymGrid(grid)) {
            return new ParsedSheet(name, List.of(), grid, true);
        }
        int headerRow = 0;
        for (int i = 0; i < Math.min(10, grid.size()); i++) {
            if (grid.get(i).stream().anyMatch(c -> Headers.role(c) == Headers.Role.DATE)) {
                headerRow = i;
                break;
            }
        }
        if (grid.isEmpty()) {
            return new ParsedSheet(name, List.of(), List.of(), false);
        }
        List<String> headers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<String> raw = grid.get(headerRow);
        int width = raw.size();
        for (int i = headerRow + 1; i < grid.size(); i++) {
            width = Math.max(width, grid.get(i).size());
        }
        for (int c = 0; c < width; c++) {
            String h = c < raw.size() && !raw.get(c).isBlank() ? raw.get(c).strip() : "Column " + (c + 1);
            if (h.length() > 200) {
                h = h.substring(0, 200);
            }
            String unique = h;
            for (int n = 2; !seen.add(unique.toLowerCase(Locale.ROOT)); n++) {
                unique = h + " (" + n + ")";
            }
            headers.add(unique);
        }
        List<List<String>> rows = new ArrayList<>();
        for (int i = headerRow + 1; i < grid.size(); i++) {
            List<String> row = new ArrayList<>(grid.get(i));
            while (row.size() < width) {
                row.add("");
            }
            rows.add(List.copyOf(row));
        }
        return new ParsedSheet(name, List.copyOf(headers), List.copyOf(rows), false);
    }

    // --- Text ---

    private static final String MONTHS = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?";
    private static final String WEEKDAY = "(?:(?:mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)[a-z]*,?\\s+)?";
    private static final Pattern ISO = Pattern.compile("^\\[?(\\d{4})-(\\d{1,2})-(\\d{1,2})");
    private static final Pattern NUMERIC = Pattern.compile("^\\[?(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})(?!\\d)");
    private static final Pattern DAY_MONTH = Pattern.compile(
            "^\\[?" + WEEKDAY + "(\\d{1,2})(?:st|nd|rd|th)?\\s+" + MONTHS + ",?\\s+(\\d{4})", Pattern.CASE_INSENSITIVE);
    private static final Pattern MONTH_DAY = Pattern.compile(
            "^\\[?" + WEEKDAY + MONTHS + "\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})", Pattern.CASE_INSENSITIVE);
    private static final Pattern AFTER_DATE = Pattern.compile(
            "^[\\s,\\]]*(?:\\d{1,2}[:.]\\d{2}(?::\\d{2})?\\s*(?:[ap]\\.?m\\.?)?)?[\\s\\]\\-–—:,]*",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> MONTH_KEYS =
            List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");

    private static Parsed text(String text) {
        Map<LocalDate, StringBuilder> days = new LinkedHashMap<>();
        LocalDate current = null;
        int before = 0;
        for (String line : text.split("\\R")) {
            String stripped = line.strip();
            if (stripped.isEmpty()) {
                continue;
            }
            Optional<DatedLine> dated = datedLine(stripped);
            if (dated.isPresent()) {
                current = dated.get().date();
                StringBuilder passage = days.computeIfAbsent(current, d -> new StringBuilder());
                append(passage, dated.get().rest());
            } else if (current != null) {
                append(days.get(current), stripped);
            } else {
                before++;
            }
        }
        if (days.isEmpty()) {
            throw Problems.badRequest(
                    "No dates found in that text. Start each day's notes with its date, such as 2026-03-02 or 2/3/2026.");
        }
        if (days.size() > MAX_ROWS) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A file can hold at most " + MAX_ROWS + " days.");
        }
        List<List<String>> rows = new ArrayList<>();
        days.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e ->
                        rows.add(List.of(e.getKey().toString(), e.getValue().toString())));
        List<String> notes = new ArrayList<>();
        if (before > 0) {
            notes.add(
                    before == 1
                            ? "1 line before the first date was left out."
                            : before + " lines before the first date were left out.");
        }
        return new Parsed(ImportKind.TEXT, List.of(new ParsedSheet("Text", List.of(DATE, NOTES), rows, false)), notes);
    }

    private static void append(StringBuilder passage, String text) {
        if (text.isBlank() || passage.length() >= MAX_PASSAGE) {
            return;
        }
        if (!passage.isEmpty()) {
            passage.append('\n');
        }
        passage.append(text, 0, Math.min(text.length(), MAX_PASSAGE - passage.length()));
    }

    record DatedLine(LocalDate date, String rest) {}

    /** A line that starts with a date, and what follows it, without a time or chat separator. */
    static Optional<DatedLine> datedLine(String line) {
        try {
            Matcher m = ISO.matcher(line);
            if (m.find()) {
                return Optional.of(dated(
                        LocalDate.of(
                                Integer.parseInt(m.group(1)),
                                Integer.parseInt(m.group(2)),
                                Integer.parseInt(m.group(3))),
                        line,
                        m.end()));
            }
            m = NUMERIC.matcher(line);
            if (m.find()) {
                int year = Integer.parseInt(m.group(3));
                return Optional.of(dated(
                        LocalDate.of(
                                year < 100 ? 2000 + year : year,
                                Integer.parseInt(m.group(2)),
                                Integer.parseInt(m.group(1))),
                        line,
                        m.end()));
            }
            m = DAY_MONTH.matcher(line);
            if (m.find()) {
                return Optional.of(dated(
                        LocalDate.of(Integer.parseInt(m.group(3)), month(m.group(2)), Integer.parseInt(m.group(1))),
                        line,
                        m.end()));
            }
            m = MONTH_DAY.matcher(line);
            if (m.find()) {
                return Optional.of(dated(
                        LocalDate.of(Integer.parseInt(m.group(3)), month(m.group(1)), Integer.parseInt(m.group(2))),
                        line,
                        m.end()));
            }
        } catch (java.time.DateTimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static DatedLine dated(LocalDate date, String line, int end) {
        String rest = line.substring(end);
        Matcher after = AFTER_DATE.matcher(rest);
        if (after.find()) {
            rest = rest.substring(after.end());
        }
        return new DatedLine(date, rest.strip());
    }

    private static int month(String name) {
        return MONTH_KEYS.indexOf(name.substring(0, 3).toLowerCase(Locale.ROOT)) + 1;
    }

    // --- Decoding ---

    private static String decode(byte[] content) {
        try {
            return stripBom(decoder(StandardCharsets.UTF_8, content));
        } catch (CharacterCodingException e) {
            return stripBom(new String(content, Charset.forName("windows-1252")));
        }
    }

    private static String strictUtf8(byte[] content) {
        try {
            return stripBom(decoder(StandardCharsets.UTF_8, content));
        } catch (CharacterCodingException e) {
            throw unsupported("That file isn't text. Upload notes or a chat export as plain UTF-8 text.");
        }
    }

    private static String decoder(Charset charset, byte[] content) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content))
                .toString();
    }

    private static String stripBom(String text) {
        String t = text.startsWith("﻿") ? text.substring(1) : text;
        if (t.indexOf('\0') >= 0) {
            throw unsupported("That file isn't text.");
        }
        return t;
    }

    private static org.springframework.web.ErrorResponseException unsupported(String detail) {
        return Problems.of(HttpStatus.UNSUPPORTED_MEDIA_TYPE, detail);
    }
}
