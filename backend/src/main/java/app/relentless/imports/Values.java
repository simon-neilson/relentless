package app.relentless.imports;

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
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads cell values: numbers, dates and marks, and the hash that identifies a row. */
final class Values {

    private Values() {}

    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d+(\\.\\d+)?");
    private static final Set<String> NO =
            Set.of("", "0", "no", "n", "false", "none", "nil", "-", "–", "—", "n/a", "na");

    /** Day-first formats, the way an Australian sheet writes dates, tried in order. */
    private static final List<DateTimeFormatter> DATES = List.of(
                    "uuuu-M-d",
                    "d/M/uuuu",
                    "d/M/uu",
                    "d-M-uuuu",
                    "d.M.uuuu",
                    "uuuu/M/d",
                    "d MMM uuuu",
                    "d MMMM uuuu",
                    "d-MMM-uuuu",
                    "d-MMM-uu",
                    "EEE d MMM uuuu",
                    "EEEE d MMMM uuuu",
                    "EEE, d MMM uuuu",
                    "MMM d, uuuu",
                    "MMMM d, uuuu")
            .stream()
            .map(Values::formatter)
            .toList();

    /** A number, ignoring thousands separators, a leading "~" and a trailing unit; null if it isn't one. */
    static BigDecimal number(String value) {
        if (value == null) {
            return null;
        }
        String v =
                value.strip().replace(",", "").replace("~", "").replaceAll("(?i)\\s*(kcal|cal|g|kg|cm|lb|lbs|in)$", "");
        if (!NUMBER.matcher(v).matches()) {
            return null;
        }
        return new BigDecimal(v);
    }

    /** A date in the given format, or in any common day-first format; null if it can't be read. */
    static LocalDate date(String value, String format) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > 10 && v.matches("\\d{4}-\\d{2}-\\d{2}[T ].*")) {
            v = v.substring(0, 10);
        }
        if (format != null && !format.isBlank()) {
            try {
                return LocalDate.parse(v, formatter(format.replace("y", "u")));
            } catch (DateTimeParseException | IllegalArgumentException e) {
                return null;
            }
        }
        for (DateTimeFormatter f : DATES) {
            try {
                return LocalDate.parse(v, f);
            } catch (DateTimeParseException e) {
                // Try the next format.
            }
        }
        return null;
    }

    /** Checks that a date format is a pattern we can use. */
    static boolean validFormat(String format) {
        try {
            formatter(format.replace("y", "u"));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static DateTimeFormatter formatter(String pattern) {
        DateTimeFormatterBuilder builder = new DateTimeFormatterBuilder().parseCaseInsensitive();
        if (pattern.contains("uu") && !pattern.contains("uuuu")) {
            // Two-digit years are this century.
            String[] parts = pattern.split("uu", -1);
            if (!parts[0].isEmpty()) {
                builder.appendPattern(parts[0]);
            }
            builder.appendValueReduced(ChronoField.YEAR, 2, 2, 2000);
            if (parts.length > 1 && !parts[1].isEmpty()) {
                builder.appendPattern(parts[1]);
            }
        } else {
            builder.appendPattern(pattern);
        }
        return builder.toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
    }

    /** A mark means yes unless it's blank, 0, no, false, none or a dash. */
    static boolean marked(String value) {
        return value != null && !NO.contains(value.strip().toLowerCase(Locale.ROOT));
    }

    /** A plain yes mark, such as "x", "y", "1" or a tick, rather than a description. */
    static boolean plainMark(String value) {
        String v = value.strip().toLowerCase(Locale.ROOT);
        return Set.of("x", "y", "yes", "1", "true", "✓", "✔", "*", "done").contains(v);
    }

    /**
     * The source reference of a row: {@code import:} and the SHA-256 of its date and its other cells,
     * normalised. Re-running an import, or importing the same rows from another file, finds it.
     */
    static String sourceRef(LocalDate date, List<String> cells, int dateColumn) {
        StringBuilder normalised = new StringBuilder(date.toString());
        for (int i = 0; i < cells.size(); i++) {
            if (i == dateColumn) {
                continue;
            }
            normalised.append('\u001f').append(normalise(cells.get(i)));
        }
        String text = normalised.toString().replaceAll("\u001f+$", "");
        return "import:" + sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String normalise(String cell) {
        String v = cell == null ? "" : cell.strip().replaceAll("\\s+", " ");
        BigDecimal n = number(v);
        if (n != null && NUMBER.matcher(v).matches()) {
            return n.stripTrailingZeros().toPlainString();
        }
        return v.toLowerCase(Locale.ROOT);
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
