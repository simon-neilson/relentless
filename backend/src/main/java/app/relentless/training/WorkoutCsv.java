package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * Reads the CSV workout exports of other workout apps (FR-TRN-50), one row per set. The layout is
 * told by the columns' shape: one with a "Set Order" column and spaced headers, or one with
 * snake_case headers such as "exercise_title" and "start_time". Columns are found by their names, not
 * their places, since apps change their layout over the years. Nothing is assumed that the file doesn't say: a set keeps the unit it was
 * written in, and only the sets the file holds are read.
 */
final class WorkoutCsv {

    /** Pounds to kilograms, exactly. */
    static final BigDecimal KG_PER_LB = new BigDecimal("0.45359237");

    static final BigDecimal M_PER_MILE = new BigDecimal("1609.344");

    /** Far more than years of training: about 200 sets a week for 20 years. */
    static final int MAX_ROWS = 250_000;

    private static final int MAX_CELL = 2_000;

    /** How a file's columns are laid out. */
    enum Layout {
        /** Spaced headers, with a "Set Order" column: a number, or W, D or F. */
        SET_ORDER,
        /** snake_case headers, with a "set_type" column. */
        SNAKE_CASE
    }

    /** The unit a file's weights are in. */
    enum Unit {
        KG,
        LB
    }

    /**
     * A file read.
     *
     * @param unit the unit its weights are in
     * @param unitFromFile true when the file says so; false when it was given or assumed
     * @param skippedRows rows that aren't sets, such as rest timers
     */
    record File(Layout layout, Unit unit, boolean unitFromFile, List<Workout> workouts, int skippedRows) {}

    /**
     * A session in the file, in the order the file gives it.
     *
     * @param end null when the file gives no length
     */
    record Workout(String title, LocalDateTime start, LocalDateTime end, String notes, List<Movement> exercises) {}

    /** An exercise in a session, with its sets in order. */
    record Movement(String name, List<Lift> sets) {}

    /**
     * A set as the file has it. Figures the file left empty or at zero are null.
     *
     * @param amount the weight as written, in the file's unit; null when none
     * @param weightKg the same weight in kilograms, exact
     * @param failure the app marked it as taken to failure
     */
    record Lift(
            SetKind kind,
            BigDecimal amount,
            BigDecimal weightKg,
            Integer reps,
            Integer seconds,
            BigDecimal meters,
            BigDecimal rpe,
            boolean failure,
            String notes) {}

    private WorkoutCsv() {}

    /**
     * Reads an export in either layout.
     *
     * @param weightUnit the unit to read weights in when the file doesn't say; kilograms if null
     */
    static File read(byte[] content, Unit weightUnit) {
        List<List<String>> rows = rows(decode(content));
        if (rows.isEmpty()) {
            throw invalid("That file is empty.");
        }
        Map<String, Integer> header = header(rows.getFirst());
        if (header.containsKey("exercise_title") && header.containsKey("start_time")) {
            return snakeCase(header, rows, weightUnit);
        }
        if (header.containsKey("exercise name") && header.containsKey("set order")) {
            return setOrder(header, rows, weightUnit);
        }
        throw invalid("That doesn't look like a workout export. Export your workouts as CSV from the other app's"
                + " settings and choose that file.");
    }

    // --- The "Set Order" layout ---

    private static final Pattern SPACED_WEIGHT = Pattern.compile("^weight(?: \\((kg|kgs|lb|lbs)\\))?$");
    private static final Pattern SPACED_DISTANCE =
            Pattern.compile("^distance(?: \\((m|meters|metres|km|mi|miles)\\))?$");

    private static File setOrder(Map<String, Integer> header, List<List<String>> rows, Unit given) {
        Column date = Column.required(header, "date");
        Column title = Column.required(header, "workout name");
        Column exercise = Column.required(header, "exercise name");
        Column order = Column.required(header, "set order");
        Column reps = Column.optional(header, "reps");
        Column seconds = Column.optional(header, "seconds");
        Column notes = Column.optional(header, "notes");
        Column workoutNotes = Column.optional(header, "workout notes");
        Column rpe = Column.optional(header, "rpe");
        Column duration = Column.optional(header, "duration");
        boolean durationSeconds = false;
        if (duration == null) {
            duration = Column.optional(header, "duration (sec)");
            durationSeconds = duration != null;
        }
        Column weight = null;
        Unit unit = given == null ? Unit.KG : given;
        boolean unitFromFile = false;
        Column distance = null;
        String distanceUnit = "km";
        for (Map.Entry<String, Integer> h : header.entrySet()) {
            Matcher w = SPACED_WEIGHT.matcher(h.getKey());
            if (w.matches()) {
                weight = new Column(h.getValue());
                if (w.group(1) != null) {
                    unit = w.group(1).startsWith("kg") ? Unit.KG : Unit.LB;
                    unitFromFile = true;
                }
            }
            Matcher d = SPACED_DISTANCE.matcher(h.getKey());
            if (d.matches()) {
                distance = new Column(h.getValue());
                if (d.group(1) != null) {
                    distanceUnit = d.group(1);
                }
            }
        }

        Map<String, WorkoutBuilder> workouts = new LinkedHashMap<>();
        int skipped = 0;
        for (List<String> row : rows.subList(1, rows.size())) {
            String setOrder = order.text(row);
            SetKind kind;
            boolean failure = false;
            if (setOrder.matches("\\d+")) {
                kind = SetKind.WORKING;
            } else if (setOrder.equalsIgnoreCase("W")) {
                kind = SetKind.WARMUP;
            } else if (setOrder.equalsIgnoreCase("D")) {
                kind = SetKind.DROP;
            } else if (setOrder.equalsIgnoreCase("F")) {
                kind = SetKind.WORKING;
                failure = true;
            } else {
                // Rest timers and notes rows aren't sets.
                skipped++;
                continue;
            }
            String name = exercise.text(row);
            if (name.isEmpty()) {
                skipped++;
                continue;
            }
            LocalDateTime start = dateTime(date.text(row));
            String workoutTitle = title.text(row);
            String key = start + "|" + workoutTitle;
            WorkoutBuilder builder = workouts.get(key);
            if (builder == null) {
                Integer length = duration == null
                        ? null
                        : durationSeconds ? lengthSeconds(duration.text(row)) : spacedDuration(duration.text(row));
                LocalDateTime end = length == null || length <= 0 ? null : start.plusSeconds(length);
                builder = new WorkoutBuilder(
                        workoutTitle, start, end, workoutNotes == null ? "" : workoutNotes.text(row));
                workouts.put(key, builder);
            }
            BigDecimal amount = weight == null ? null : positive(weight.text(row));
            builder.add(
                    name,
                    new Lift(
                            kind,
                            amount,
                            kg(amount, unit),
                            reps == null ? null : positiveInt(reps.text(row)),
                            seconds == null ? null : positiveInt(seconds.text(row)),
                            distance == null ? null : meters(distance.text(row), distanceUnit),
                            rpe == null ? null : rpe(rpe.text(row)),
                            failure,
                            notes == null ? "" : notes.text(row)));
        }
        return new File(Layout.SET_ORDER, unit, unitFromFile, build(workouts), skipped);
    }

    private static final Pattern SPACED_LENGTH = Pattern.compile("(\\d{1,6})\\s*([hms])");

    /** The longest session length read: a day. Anything longer is no session's, so it's left unread. */
    static final long MAX_LENGTH_SECONDS = 24 * 3600;

    /** A session length, such as "1h 5m", "45m" or "30s", in seconds; null if unreadable or over a day. */
    static Integer spacedDuration(String text) {
        long total;
        if (text.matches("\\d{1,6}")) {
            total = Long.parseLong(text);
        } else {
            Matcher m = SPACED_LENGTH.matcher(text.toLowerCase(Locale.ROOT));
            total = 0;
            boolean found = false;
            while (m.find() && total <= MAX_LENGTH_SECONDS) {
                found = true;
                long n = Long.parseLong(m.group(1));
                if (n > MAX_LENGTH_SECONDS) {
                    return null;
                }
                total += switch (m.group(2)) {
                    case "h" -> n * 3600;
                    case "m" -> n * 60;
                    default -> n;
                };
            }
            if (!found) {
                return null;
            }
        }
        return total > MAX_LENGTH_SECONDS ? null : (int) total;
    }

    // --- The snake_case layout ---

    private static File snakeCase(Map<String, Integer> header, List<List<String>> rows, Unit given) {
        Column title = Column.required(header, "title");
        Column start = Column.required(header, "start_time");
        Column end = Column.optional(header, "end_time");
        Column description = Column.optional(header, "description");
        Column exercise = Column.required(header, "exercise_title");
        Column exerciseNotes = Column.optional(header, "exercise_notes");
        Column setType = Column.optional(header, "set_type");
        Column reps = Column.optional(header, "reps");
        Column seconds = Column.optional(header, "duration_seconds");
        Column rpe = Column.optional(header, "rpe");
        Column weight = Column.optional(header, "weight_kg");
        Unit unit = Unit.KG;
        boolean unitFromFile = weight != null;
        if (weight == null) {
            weight = Column.optional(header, "weight_lbs");
            if (weight != null) {
                unit = Unit.LB;
                unitFromFile = true;
            } else if (given != null) {
                unit = given;
            }
        }
        Column distance = Column.optional(header, "distance_km");
        String distanceUnit = "km";
        if (distance == null) {
            distance = Column.optional(header, "distance_miles");
            distanceUnit = "mi";
        }

        Map<String, WorkoutBuilder> workouts = new LinkedHashMap<>();
        int skipped = 0;
        for (List<String> row : rows.subList(1, rows.size())) {
            String name = exercise.text(row);
            if (name.isEmpty()) {
                skipped++;
                continue;
            }
            String type = setType == null ? "normal" : setType.text(row).toLowerCase(Locale.ROOT);
            SetKind kind = switch (type) {
                case "warmup", "warm_up", "warm-up" -> SetKind.WARMUP;
                case "dropset", "drop_set", "drop" -> SetKind.DROP;
                default -> SetKind.WORKING;
            };
            LocalDateTime from = dateTime(start.text(row));
            String workoutTitle = title.text(row);
            String key = from + "|" + workoutTitle;
            WorkoutBuilder builder = workouts.get(key);
            if (builder == null) {
                String to = end == null ? "" : end.text(row);
                builder = new WorkoutBuilder(
                        workoutTitle,
                        from,
                        to.isEmpty() ? null : dateTime(to),
                        description == null ? "" : description.text(row));
                workouts.put(key, builder);
            }
            BigDecimal amount = weight == null ? null : positive(weight.text(row));
            builder.add(
                    name,
                    new Lift(
                            kind,
                            amount,
                            kg(amount, unit),
                            reps == null ? null : positiveInt(reps.text(row)),
                            seconds == null ? null : positiveInt(seconds.text(row)),
                            distance == null ? null : meters(distance.text(row), distanceUnit),
                            rpe == null ? null : rpe(rpe.text(row)),
                            type.equals("failure"),
                            exerciseNotes == null ? "" : exerciseNotes.text(row)));
        }
        return new File(Layout.SNAKE_CASE, unit, unitFromFile, build(workouts), skipped);
    }

    // --- Dates ---

    private static final List<DateTimeFormatter> DATE_TIMES = List.of(
            pattern("yyyy-MM-dd HH:mm[:ss]"),
            pattern("yyyy-MM-dd'T'HH:mm[:ss][.SSS][XXX]"),
            pattern("d MMM yyyy, HH:mm"),
            pattern("d MMM yyyy HH:mm"),
            pattern("MMM d, yyyy, h:mm a"),
            pattern("MMM d, yyyy h:mm a"),
            pattern("d.M.yyyy, HH:mm"),
            pattern("d.M.yyyy HH:mm"),
            pattern("yyyy/M/d HH:mm[:ss]"));

    private static DateTimeFormatter pattern(String pattern) {
        return new DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern(pattern)
                .toFormatter(Locale.ENGLISH);
    }

    /** A date and time as an export writes it, in the person's own time. */
    static LocalDateTime dateTime(String text) {
        // Some exports write the month with a full stop ("Sept.") or the hours as "a.m.".
        String t = text.strip()
                .replace("a.m.", "AM")
                .replace("p.m.", "PM")
                .replaceAll("(?<=\\d) ?am$", " AM")
                .replaceAll("(?<=\\d) ?pm$", " PM")
                .replaceAll("(?<=[A-Za-z]{3})[a-z]*\\.?(?= \\d)", "");
        for (DateTimeFormatter f : DATE_TIMES) {
            try {
                return LocalDateTime.parse(t, f).truncatedTo(ChronoUnit.SECONDS);
            } catch (DateTimeParseException e) {
                // Try the next way of writing it.
            }
        }
        throw invalid("The file has a date Relentless can't read. Export it again with your phone set to"
                + " English, or ask us to add the format.");
    }

    // --- Figures ---

    private static BigDecimal number(String text) {
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw invalid("The file has a number Relentless can't read.");
        }
    }

    private static BigDecimal positive(String text) {
        BigDecimal n = number(text);
        return n == null || n.signum() <= 0 ? null : n.stripTrailingZeros();
    }

    private static Integer positiveInt(String text) {
        BigDecimal n = positive(text);
        if (n == null) {
            return null;
        }
        if (n.compareTo(BigDecimal.valueOf(1_000_000)) > 0) {
            throw invalid("The file has a number too large to be a set's.");
        }
        return n.setScale(0, RoundingMode.HALF_UP).intValue();
    }

    /** A length given in seconds; null if empty, unreadable or over a day. */
    private static Integer lengthSeconds(String text) {
        BigDecimal n = number(text);
        if (n == null || n.signum() <= 0 || n.compareTo(BigDecimal.valueOf(MAX_LENGTH_SECONDS)) > 0) {
            return null;
        }
        return n.setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal rpe(String text) {
        BigDecimal n = positive(text);
        if (n == null || n.compareTo(BigDecimal.ONE) < 0 || n.compareTo(BigDecimal.TEN) > 0) {
            return null;
        }
        return n.setScale(1, RoundingMode.HALF_UP);
    }

    /** [amount] in kilograms, exact; null when there's none. */
    static BigDecimal kg(BigDecimal amount, Unit unit) {
        if (amount == null) {
            return null;
        }
        return unit == Unit.LB ? amount.multiply(KG_PER_LB) : amount;
    }

    private static BigDecimal meters(String text, String unit) {
        BigDecimal n = positive(text);
        if (n == null) {
            return null;
        }
        BigDecimal m = switch (unit) {
            case "km" -> n.multiply(BigDecimal.valueOf(1000));
            case "mi", "miles" -> n.multiply(M_PER_MILE);
            default -> n;
        };
        return m.setScale(1, RoundingMode.HALF_UP);
    }

    // --- CSV ---

    private static String decode(byte[] content) {
        String text;
        try {
            text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException e) {
            text = new String(content, Charset.forName("windows-1252"));
        }
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        if (text.indexOf('\0') >= 0) {
            throw invalid("That file isn't a CSV export.");
        }
        return text;
    }

    /** RFC 4180 rows, comma or semicolon separated, quotes and line breaks in quotes allowed. */
    static List<List<String>> rows(String text) {
        int lineEnd = text.indexOf('\n');
        String first = lineEnd < 0 ? text : text.substring(0, lineEnd);
        char delimiter = first.chars().filter(c -> c == ';').count()
                        > first.chars().filter(c -> c == ',').count()
                ? ';'
                : ',';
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
                throw problem(
                        HttpStatus.CONTENT_TOO_LARGE,
                        "A file can hold at most " + MAX_ROWS + " sets. Export a shorter"
                                + " period and load each in turn.");
            }
            out.add(row);
        }
    }

    private static Map<String, Integer> header(List<String> row) {
        Map<String, Integer> header = new HashMap<>();
        for (int i = 0; i < row.size(); i++) {
            header.putIfAbsent(row.get(i).strip().toLowerCase(Locale.ROOT), i);
        }
        return header;
    }

    private record Column(int index) {

        static Column required(Map<String, Integer> header, String name) {
            return Optional.ofNullable(optional(header, name))
                    .orElseThrow(() -> invalid("The file has no \"" + name + "\" column. Export it again from the"
                            + " app, and choose the CSV it makes without changing it."));
        }

        static Column optional(Map<String, Integer> header, String name) {
            Integer at = header.get(name);
            return at == null ? null : new Column(at);
        }

        String text(List<String> row) {
            return index < row.size() ? row.get(index).strip() : "";
        }
    }

    private static final class WorkoutBuilder {
        private final String title;
        private final LocalDateTime start;
        private final LocalDateTime end;
        private final String notes;
        private final Map<String, List<Lift>> exercises = new LinkedHashMap<>();

        WorkoutBuilder(String title, LocalDateTime start, LocalDateTime end, String notes) {
            this.title = title;
            this.start = start;
            this.end = end;
            this.notes = notes;
        }

        void add(String exercise, Lift lift) {
            exercises.computeIfAbsent(exercise, k -> new ArrayList<>()).add(lift);
        }

        Workout build() {
            List<Movement> movements = new ArrayList<>();
            exercises.forEach((name, sets) -> movements.add(new Movement(name, List.copyOf(sets))));
            return new Workout(title, start, end, notes, List.copyOf(movements));
        }
    }

    private static List<Workout> build(Map<String, WorkoutBuilder> workouts) {
        return workouts.values().stream()
                .map(WorkoutBuilder::build)
                .sorted((a, b) -> a.start().compareTo(b.start()))
                .toList();
    }

    private static RuntimeException invalid(String detail) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
