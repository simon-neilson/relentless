package app.relentless.money;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads a file from internet banking (FR-MON-06): OFX and QFX, QIF, and CSV. OFX, QFX and QIF say
 * what each field is, so they need no mapping. A CSV's columns are matched by code from its header
 * and first rows, and the mapping is shown to confirm. No bank is named here: a header is matched by
 * the plain words banks use, so a new bank's export works without a change.
 *
 * <p>Nothing is guessed: a row whose date or amount can't be read is counted and left out, never
 * filled in (FR-MON-03).
 */
final class MoneyFiles {

    static final int MAX_ROWS = 20_000;
    private static final int MAX_CELL = 2_000;
    private static final int SAMPLE = 5;
    private static final int DETECT_ROWS = 60;

    /** The date layouts a file may use. Day first comes before month first, so 3/4 reads as 3 April. */
    static final List<String> DATE_FORMATS = List.of(
            "d/M/uuuu",
            "d/M/uu",
            "uuuu-M-d",
            "uuuu/M/d",
            "d-M-uuuu",
            "d.M.uuuu",
            "d MMM uuuu",
            "d MMM uu",
            "d-MMM-uuuu",
            "d-MMM-uu",
            "uuuuMMdd",
            "M/d/uuuu",
            "M/d/uu");

    private static final Map<String, DateTimeFormatter> FORMATTERS = formatters();
    /** Where a time after a date starts, such as " 10:30" or "T10:30:00". */
    private static final Pattern TIME = Pattern.compile("[ T]\\d{1,2}:\\d{2}");

    private static final Pattern AMOUNT = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d{1,2})?|\\.\\d{1,2})");
    private static final Pattern LETTERS = Pattern.compile("\\p{L}");

    private static final List<String> DESCRIPTION_WORDS =
            List.of("description", "narrative", "details", "payee", "merchant", "particulars", "memo", "transaction");
    private static final List<String> OUT_WORDS = List.of("debit", "withdraw", "money out", "paid out", "spent");
    private static final List<String> IN_WORDS = List.of("credit", "deposit", "money in", "paid in", "received");

    private MoneyFiles() {}

    enum Format {
        CSV,
        OFX,
        QIF
    }

    /** A record read from the file. The description is as the bank wrote it; it's cleaned before saving. */
    record Row(LocalDate on, long cents, String description, String sourceId) {}

    /** The account's balance at the end of a day, as the file states it. */
    record Statement(LocalDate on, long cents) {}

    /**
     * How a CSV's columns are read, each counted from 0. An amount column, or a money-out and a
     * money-in column. {@code negate} turns signs round for a file that shows spending as positive.
     */
    record CsvMapping(
            boolean header,
            int date,
            String dateFormat,
            @Nullable Integer amount,
            @Nullable Integer moneyOut,
            @Nullable Integer moneyIn,
            List<Integer> description,
            @Nullable Integer balance,
            boolean negate) {}

    /**
     * What came out of a file.
     *
     * @param unreadable rows left out because their date or amount couldn't be read
     * @param periodEnd the last day the file says it covers, when it says (OFX)
     * @param accountLast4 the last four digits of the account the file is for, when it says
     * @param mapping a CSV's mapping, or null when it couldn't be matched or the file isn't a CSV
     * @param signature the CSV's shape, for finding its saved mapping
     */
    record Parsed(
            Format format,
            List<Row> rows,
            int unreadable,
            @Nullable Statement statement,
            @Nullable LocalDate periodEnd,
            @Nullable String accountLast4,
            List<String> headers,
            List<List<String>> sample,
            @Nullable CsvMapping mapping,
            @Nullable String signature) {}

    /** What kind of file this is, from its content. */
    static Format format(String text) {
        String head = text.substring(0, Math.min(text.length(), 4000)).toUpperCase(Locale.ROOT);
        if (head.contains("OFXHEADER") || head.contains("<OFX>")) {
            return Format.OFX;
        }
        if (head.stripLeading().startsWith("!TYPE:") || head.stripLeading().startsWith("!ACCOUNT")) {
            return Format.QIF;
        }
        return Format.CSV;
    }

    /** The file's text: UTF-8, without a byte order mark. */
    static String text(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    /** Reads a file, with a CSV mapping saved or chosen before; null to match one from the file. */
    static Parsed parse(String text, @Nullable CsvMapping mapping) {
        return switch (format(text)) {
            case OFX -> ofx(text);
            case QIF -> qif(text);
            case CSV -> csv(text, mapping);
        };
    }

    // --- OFX and QFX ---

    private static final Pattern TAG_NAME = Pattern.compile("/?[A-Za-z][A-Za-z0-9.]{0,39}");

    /** An OFX tag: its name in capitals, where it starts and where its text starts. */
    private record Tag(String name, int start, int end) {}

    /**
     * Every tag in the file, found in one pass, so a large or odd file can't make reading slow. Text
     * that only looks like a tag is skipped.
     */
    private static List<Tag> tags(String text) {
        List<Tag> tags = new ArrayList<>();
        int close = -1;
        for (int i = text.indexOf('<'); i >= 0; i = text.indexOf('<', i + 1)) {
            if (close < i) {
                close = text.indexOf('>', i);
                if (close < 0) {
                    break;
                }
            }
            if (close - i - 1 <= 41) {
                String name = text.substring(i + 1, close);
                if (TAG_NAME.matcher(name).matches()) {
                    tags.add(new Tag(name.toUpperCase(Locale.ROOT), i, close + 1));
                }
            }
        }
        return tags;
    }

    /** The text after the tag at {@code from}, up to the next of the given tags or the end of the file. */
    private static String block(String text, List<Tag> tags, int from, Set<String> ends) {
        for (int k = from + 1; k < tags.size(); k++) {
            if (ends.contains(tags.get(k).name())) {
                return text.substring(tags.get(from).end(), tags.get(k).start());
            }
        }
        return text.substring(tags.get(from).end());
    }

    private static int first(List<Tag> tags, String name) {
        for (int k = 0; k < tags.size(); k++) {
            if (tags.get(k).name().equals(name)) {
                return k;
            }
        }
        return -1;
    }

    private static Parsed ofx(String text) {
        List<Row> rows = new ArrayList<>();
        int unreadable = 0;
        List<Tag> tags = tags(text);
        Set<String> transactionEnds = Set.of("/STMTTRN", "STMTTRN", "/BANKTRANLIST");
        for (int k = 0; k < tags.size(); k++) {
            if (!tags.get(k).name().equals("STMTTRN")) {
                continue;
            }
            String block = block(text, tags, k, transactionEnds);
            LocalDate on = ofxDate(ofxField(block, "DTPOSTED"));
            Long cents = cents(ofxField(block, "TRNAMT"));
            if (on == null || cents == null || cents == 0) {
                unreadable++;
                continue;
            }
            String name = ofxField(block, "NAME");
            String memo = ofxField(block, "MEMO");
            String description = join(name, memo);
            String fitId = ofxField(block, "FITID");
            rows.add(new Row(on, cents, description, fitId == null ? "" : "ofx:" + fitId));
            limit(rows);
        }
        Statement statement = null;
        int ledger = first(tags, "LEDGERBAL");
        if (ledger >= 0) {
            String block = block(text, tags, ledger, Set.of("/LEDGERBAL", "AVAILBAL", "/STMTRS", "/CCSTMTRS"));
            Long cents = cents(ofxField(block, "BALAMT"));
            LocalDate on = ofxDate(ofxField(block, "DTASOF"));
            if (cents != null && on != null) {
                statement = new Statement(on, cents);
            }
        }
        LocalDate periodEnd = null;
        int list = first(tags, "BANKTRANLIST");
        if (list >= 0) {
            periodEnd = ofxDate(ofxField(block(text, tags, list, Set.of("STMTTRN", "/BANKTRANLIST")), "DTEND"));
        }
        return new Parsed(
                Format.OFX,
                withIds(rows),
                unreadable,
                statement,
                periodEnd,
                last4(ofxField(text, "ACCTID")),
                List.of(),
                List.of(),
                null,
                null);
    }

    /** A field's value: OFX 1 leaves tags open, so the value runs to the next tag or line end. */
    private static @Nullable String ofxField(String block, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">([^<\\r\\n]*)", Pattern.CASE_INSENSITIVE)
                .matcher(block);
        if (!m.find()) {
            return null;
        }
        String value = m.group(1)
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .strip();
        return value.isEmpty() ? null : value;
    }

    private static @Nullable LocalDate ofxDate(@Nullable String value) {
        if (value == null || value.length() < 8) {
            return null;
        }
        return date(value.substring(0, 8), "uuuuMMdd");
    }

    // --- QIF ---

    private static Parsed qif(String text) {
        record Raw(String date, String amount, String description) {}
        List<Raw> raws = new ArrayList<>();
        String date = null;
        String amount = null;
        String payee = null;
        String memo = null;
        for (String line : text.split("\\r?\\n")) {
            if (line.isBlank()) {
                continue;
            }
            char code = line.charAt(0);
            String rest = line.substring(1).strip();
            switch (code) {
                case 'D' -> date = rest;
                case 'T' -> amount = rest;
                case 'U' -> {
                    if (amount == null) {
                        amount = rest;
                    }
                }
                case 'P' -> payee = rest;
                case 'M' -> memo = rest;
                case '^' -> {
                    if (date != null || amount != null) {
                        raws.add(new Raw(
                                date == null ? "" : date.replace('\'', '/').replace(" ", ""),
                                amount == null ? "" : amount,
                                join(payee, memo)));
                        if (raws.size() > MAX_ROWS) {
                            throw tooMany();
                        }
                    }
                    date = null;
                    amount = null;
                    payee = null;
                    memo = null;
                }
                default -> {
                    // Headers, categories, cheque numbers and splits aren't needed.
                }
            }
        }
        String dateFormat = dateFormat(raws.stream().map(Raw::date).toList());
        List<Row> rows = new ArrayList<>();
        int unreadable = 0;
        for (Raw raw : raws) {
            LocalDate on = dateFormat == null ? null : date(raw.date(), dateFormat);
            Long cents = cents(raw.amount());
            if (on == null || cents == null || cents == 0) {
                unreadable++;
                continue;
            }
            rows.add(new Row(on, cents, raw.description(), ""));
        }
        return new Parsed(Format.QIF, withIds(rows), unreadable, null, null, null, List.of(), List.of(), null, null);
    }

    // --- CSV ---

    private static Parsed csv(String text, @Nullable CsvMapping chosen) {
        List<List<String>> table = table(text);
        int width = table.stream().mapToInt(List::size).max().orElse(0);
        boolean header = !table.isEmpty() && table.getFirst().stream().noneMatch(c -> anyDate(c));
        List<String> headers = header ? table.getFirst() : List.of();
        List<List<String>> data = header ? table.subList(1, table.size()) : table;
        CsvMapping mapping = chosen != null ? valid(chosen, width) : detect(headers, data, width);
        String signature = signature(headers, data, width);
        List<List<String>> sample = new ArrayList<>();
        for (List<String> row : data.subList(0, Math.min(SAMPLE, data.size()))) {
            sample.add(row.stream()
                    .map(c -> {
                        String masked = MoneyDescriptions.mask(c);
                        return masked == null ? "" : masked;
                    })
                    .toList());
        }
        if (mapping == null) {
            return new Parsed(Format.CSV, List.of(), 0, null, null, null, headers, sample, null, signature);
        }
        List<List<String>> body = mapping.header() ? table.subList(Math.min(1, table.size()), table.size()) : table;
        List<Row> rows = new ArrayList<>();
        List<Long> balances = new ArrayList<>();
        int unreadable = 0;
        for (List<String> row : body) {
            LocalDate on = date(cell(row, mapping.date()), mapping.dateFormat());
            Long cents = amount(row, mapping);
            if (on == null || cents == null || cents == 0) {
                unreadable++;
                continue;
            }
            StringBuilder description = new StringBuilder();
            for (int column : mapping.description()) {
                String value = cell(row, column);
                if (!value.isEmpty()) {
                    description.append(description.isEmpty() ? "" : " ").append(value);
                }
            }
            rows.add(new Row(on, cents, description.toString(), ""));
            Integer balanceColumn = mapping.balance();
            balances.add(balanceColumn == null ? null : cents(cell(row, balanceColumn)));
        }
        return new Parsed(
                Format.CSV,
                withIds(rows),
                unreadable,
                csvStatement(rows, balances),
                null,
                null,
                headers,
                sample,
                mapping,
                signature);
    }

    private static @Nullable Long amount(List<String> row, CsvMapping mapping) {
        Integer amountColumn = mapping.amount();
        Integer outColumn = mapping.moneyOut();
        Integer inColumn = mapping.moneyIn();
        Long cents = null;
        if (amountColumn != null) {
            cents = cents(cell(row, amountColumn));
        } else {
            Long out = outColumn == null ? null : cents(cell(row, outColumn));
            Long in = inColumn == null ? null : cents(cell(row, inColumn));
            if (out != null && out != 0) {
                cents = -Math.abs(out);
            } else if (in != null && in != 0) {
                cents = Math.abs(in);
            }
        }
        if (cents == null || !mapping.negate()) {
            return cents;
        }
        return -cents.longValue();
    }

    /**
     * The balance at the end of the file's last day: the balance column of that day's last record,
     * whichever way round the file is sorted.
     */
    private static @Nullable Statement csvStatement(List<Row> rows, List<Long> balances) {
        if (rows.isEmpty()) {
            return null;
        }
        boolean newestFirst = rows.getFirst().on().isAfter(rows.getLast().on());
        LocalDate last = rows.stream().map(Row::on).max(LocalDate::compareTo).orElseThrow();
        Long balance = null;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).on().equals(last)) {
                balance = balances.get(i);
                if (newestFirst) {
                    break;
                }
            }
        }
        return balance == null ? null : new Statement(last, balance);
    }

    /** Matches the columns from the header's words, then from what the first rows hold. */
    static @Nullable CsvMapping detect(List<String> headers, List<List<String>> data, int width) {
        List<List<String>> rows = data.subList(0, Math.min(DETECT_ROWS, data.size()));
        if (rows.isEmpty()) {
            return null;
        }
        Integer date = null;
        String dateFormat = null;
        Integer amount = null;
        Integer out = null;
        Integer in = null;
        Integer balance = null;
        Integer description = null;
        List<String> lower =
                headers.stream().map(h -> h.strip().toLowerCase(Locale.ROOT)).toList();
        for (int i = 0; i < lower.size(); i++) {
            String h = lower.get(i);
            if (h.contains("date") && (date == null || h.equals("date") || h.startsWith("transaction date"))) {
                String format = columnDateFormat(rows, i);
                if (format != null) {
                    date = i;
                    dateFormat = format;
                }
            } else if (h.contains("balance")) {
                if (balance == null) {
                    balance = i;
                }
            } else if (OUT_WORDS.stream().anyMatch(h::contains)) {
                if (out == null) {
                    out = i;
                }
            } else if (IN_WORDS.stream().anyMatch(h::contains)) {
                if (in == null) {
                    in = i;
                }
            } else if (h.contains("amount") || h.equals("value")) {
                if (amount == null) {
                    amount = i;
                }
            }
        }
        for (String word : DESCRIPTION_WORDS) {
            for (int i = 0; i < lower.size() && description == null; i++) {
                if (lower.get(i).contains(word) && !isUsed(i, date, amount, out, in, balance)) {
                    description = i;
                }
            }
        }
        if (date == null) {
            for (int i = 0; i < width && date == null; i++) {
                String format = columnDateFormat(rows, i);
                if (format != null) {
                    date = i;
                    dateFormat = format;
                }
            }
        }
        if (date == null || dateFormat == null) {
            return null;
        }
        if (amount == null && out == null && in == null) {
            List<Integer> amounts = new ArrayList<>();
            for (int i = 0; i < width; i++) {
                if (i != date && amountColumn(rows, i) && !isUsed(i, date, null, null, null, balance)) {
                    amounts.add(i);
                }
            }
            if (amounts.isEmpty()) {
                return null;
            }
            if (amounts.size() >= 2 && split(rows, amounts.get(0), amounts.get(1))) {
                out = amounts.get(0);
                in = amounts.get(1);
                if (balance == null && amounts.size() >= 3) {
                    balance = amounts.getLast();
                }
            } else {
                amount = amounts.getFirst();
                if (balance == null && amounts.size() >= 2) {
                    balance = amounts.getLast();
                }
            }
        }
        if (description == null) {
            double best = 0;
            for (int i = 0; i < width; i++) {
                if (isUsed(i, date, amount, out, in, balance)) {
                    continue;
                }
                double letters = letters(rows, i);
                if (letters > best) {
                    best = letters;
                    description = i;
                }
            }
        }
        return new CsvMapping(
                !headers.isEmpty(),
                date,
                dateFormat,
                amount,
                out,
                in,
                description == null ? List.of() : List.of(description),
                balance,
                false);
    }

    private static boolean isUsed(
            int i,
            @Nullable Integer date,
            @Nullable Integer amount,
            @Nullable Integer out,
            @Nullable Integer in,
            @Nullable Integer balance) {
        return Integer.valueOf(i).equals(date)
                || Integer.valueOf(i).equals(amount)
                || Integer.valueOf(i).equals(out)
                || Integer.valueOf(i).equals(in)
                || Integer.valueOf(i).equals(balance);
    }

    /** Two amount columns where each row fills one or the other: money out, then money in. */
    private static boolean split(List<List<String>> rows, int a, int b) {
        for (List<String> row : rows) {
            boolean hasA = !cell(row, a).isEmpty();
            boolean hasB = !cell(row, b).isEmpty();
            if (hasA == hasB) {
                return false;
            }
        }
        return true;
    }

    private static boolean amountColumn(List<List<String>> rows, int column) {
        boolean any = false;
        boolean decimal = false;
        for (List<String> row : rows) {
            String value = cell(row, column);
            if (value.isEmpty()) {
                continue;
            }
            if (cents(value) == null) {
                return false;
            }
            any = true;
            decimal |= value.contains(".");
        }
        return any && decimal;
    }

    private static double letters(List<List<String>> rows, int column) {
        long total = 0;
        for (List<String> row : rows) {
            Matcher m = LETTERS.matcher(cell(row, column));
            while (m.find()) {
                total++;
            }
        }
        return (double) total / rows.size();
    }

    private static @Nullable CsvMapping valid(CsvMapping m, int width) {
        List<Integer> columns = new ArrayList<>(m.description());
        columns.add(m.date());
        Integer amount = m.amount();
        Integer out = m.moneyOut();
        Integer in = m.moneyIn();
        Integer balance = m.balance();
        for (Integer c : new Integer[] {amount, out, in, balance}) {
            if (c != null) {
                columns.add(c);
            }
        }
        boolean inRange = columns.stream().allMatch(c -> c >= 0 && c < Math.max(width, 1));
        boolean hasAmount = amount != null || out != null || in != null;
        return inRange && hasAmount && FORMATTERS.containsKey(m.dateFormat()) ? m : null;
    }

    /**
     * A CSV's shape: its header's words, or with no header its width and which columns hold dates and
     * amounts. Files of the same shape share a saved mapping.
     */
    private static String signature(List<String> headers, List<List<String>> data, int width) {
        String shape;
        if (!headers.isEmpty()) {
            shape = "h:"
                    + String.join(
                            "\u001f",
                            headers.stream()
                                    .map(h -> h.strip().toLowerCase(Locale.ROOT))
                                    .toList());
        } else {
            List<List<String>> rows = data.subList(0, Math.min(DETECT_ROWS, data.size()));
            StringBuilder kinds = new StringBuilder("n:" + width + ":");
            for (int i = 0; i < width; i++) {
                kinds.append(columnDateFormat(rows, i) != null ? 'd' : amountColumn(rows, i) ? 'a' : 't');
            }
            shape = kinds.toString();
        }
        return sha256(shape).substring(0, 32);
    }

    // --- Cells, dates and amounts ---

    /** A CSV's rows: commas, semicolons or tabs, whichever the first line uses most; quotes allowed. */
    static List<List<String>> table(String text) {
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        char delimiter = ',';
        long best = first.chars().filter(c -> c == ',').count();
        for (char c : new char[] {';', '\t'}) {
            long n = first.chars().filter(x -> x == c).count();
            if (n > best) {
                best = n;
                delimiter = c;
            }
        }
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
                row.add(cell.toString().strip());
                cell.setLength(0);
            } else if (c == '\n') {
                row.add(cell.toString().strip());
                cell.setLength(0);
                addRow(out, row);
                row = new ArrayList<>();
            } else if (c != '\r' && cell.length() < MAX_CELL) {
                cell.append(c);
            }
        }
        row.add(cell.toString().strip());
        addRow(out, row);
        return out;
    }

    private static void addRow(List<List<String>> out, List<String> row) {
        if (row.stream().anyMatch(c -> !c.isEmpty())) {
            if (out.size() > MAX_ROWS) {
                throw tooMany();
            }
            out.add(row);
        }
    }

    private static IllegalArgumentException tooMany() {
        return new IllegalArgumentException("A file can hold at most " + MAX_ROWS + " records.");
    }

    private static String cell(List<String> row, int column) {
        return column >= 0 && column < row.size() ? row.get(column) : "";
    }

    /**
     * The date layout that reads the most of the values, at least half of those not empty, or null.
     * A tie goes to the layout listed first, so day first wins over month first.
     */
    static @Nullable String dateFormat(List<String> values) {
        List<String> present = values.stream().filter(v -> !v.isBlank()).toList();
        String best = null;
        long bestCount = 0;
        for (String format : DATE_FORMATS) {
            long count = present.stream().filter(v -> date(v, format) != null).count();
            if (count > bestCount) {
                best = format;
                bestCount = count;
            }
        }
        return bestCount > 0 && bestCount * 2 >= present.size() ? best : null;
    }

    private static @Nullable String columnDateFormat(List<List<String>> rows, int column) {
        return dateFormat(rows.stream().map(r -> cell(r, column)).toList());
    }

    private static boolean anyDate(String value) {
        return DATE_FORMATS.stream().anyMatch(f -> date(value, f) != null);
    }

    /** A day in a layout from {@link #DATE_FORMATS}; a time after it is ignored. Null if it doesn't read. */
    static @Nullable LocalDate date(String value, String format) {
        LocalDate exact = exactDate(value, format);
        if (exact != null) {
            return exact;
        }
        // A file may give some years in two digits and some in four.
        String sibling = format.endsWith("uuuu")
                ? format.substring(0, format.length() - 2)
                : format.endsWith("uu") ? format + "uu" : null;
        return sibling != null && FORMATTERS.containsKey(sibling) ? exactDate(value, sibling) : null;
    }

    private static @Nullable LocalDate exactDate(String value, String format) {
        DateTimeFormatter formatter = FORMATTERS.get(format);
        if (formatter == null || value.isBlank()) {
            return null;
        }
        String day = value.strip();
        Matcher time = TIME.matcher(day);
        if (time.find()) {
            day = day.substring(0, time.start());
        }
        try {
            LocalDate date = LocalDate.parse(day, formatter);
            // Two-digit years read as this century; anything outside these years isn't a bank record.
            return date.getYear() < 1970 || date.getYear() > 2200 ? null : date;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * An amount in cents: a sign, brackets or a trailing DR for money out, a trailing CR for money
     * in; currency signs, codes and thousands separators ignored. Null if it isn't an exact amount.
     */
    static @Nullable Long cents(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String s = value.strip().replace(" ", "").replace(" ", "");
        if (s.isEmpty()) {
            return null;
        }
        boolean negative = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1);
        }
        String upper = s.toUpperCase(Locale.ROOT);
        if (upper.endsWith("DR")) {
            negative = !negative;
            s = s.substring(0, s.length() - 2);
        } else if (upper.endsWith("CR")) {
            s = s.substring(0, s.length() - 2);
        }
        s = s.replaceAll("^[A-Za-z]{3}|[A-Za-z]{3}$", "").replace("$", "").replace(",", "");
        if (s.endsWith("-") && s.length() > 1) {
            negative = !negative;
            s = s.substring(0, s.length() - 1);
        }
        if (!AMOUNT.matcher(s).matches()) {
            return null;
        }
        try {
            long cents = new BigDecimal(s).movePointRight(2).longValueExact();
            return negative ? -cents : cents;
        } catch (ArithmeticException e) {
            return null;
        }
    }

    // --- Ids ---

    /**
     * Gives each record without its own id one made from its day, amount and description, and how
     * many like it came before it in the file. Loading the same or an overlapping file again gives the
     * same ids, so nothing is added twice, while two real records alike on one day both stay.
     */
    private static List<Row> withIds(List<Row> rows) {
        Map<String, Integer> seen = new HashMap<>();
        List<Row> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            if (!r.sourceId().isEmpty()) {
                out.add(r);
                continue;
            }
            String key =
                    r.on() + "|" + r.cents() + "|" + r.description().strip().toLowerCase(Locale.ROOT);
            int n = seen.merge(key, 1, Integer::sum);
            out.add(new Row(
                    r.on(),
                    r.cents(),
                    r.description(),
                    "row:" + sha256(key + "|" + n).substring(0, 32)));
        }
        return out;
    }

    private static @Nullable String last4(@Nullable String accountId) {
        if (accountId == null) {
            return null;
        }
        String digits = accountId.replaceAll("[^0-9]", "");
        return digits.length() < 4 ? null : digits.substring(digits.length() - 4);
    }

    private static String join(@Nullable String a, @Nullable String b) {
        if (a == null || a.isBlank()) {
            return b == null ? "" : b.strip();
        }
        if (b == null || b.isBlank() || a.contains(b.strip())) {
            return a.strip();
        }
        return a.strip() + " " + b.strip();
    }

    private static void limit(List<Row> rows) {
        if (rows.size() > MAX_ROWS) {
            throw tooMany();
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, DateTimeFormatter> formatters() {
        Map<String, DateTimeFormatter> out = new HashMap<>();
        for (String format : DATE_FORMATS) {
            DateTimeFormatterBuilder builder = new DateTimeFormatterBuilder().parseCaseInsensitive();
            if (format.endsWith("uu") && !format.endsWith("uuuu")) {
                builder.appendPattern(format.substring(0, format.length() - 2))
                        .appendValueReduced(ChronoField.YEAR, 2, 2, 2000);
            } else {
                builder.appendPattern(format);
            }
            out.put(format, builder.toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT));
        }
        return Map.copyOf(out);
    }
}
