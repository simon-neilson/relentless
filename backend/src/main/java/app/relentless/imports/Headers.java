package app.relentless.imports;

import app.relentless.imports.ImportsApi.ActivityColumn;
import app.relentless.imports.ImportsApi.ImportMapping;
import app.relentless.imports.ImportsApi.MeasurementColumn;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises columns by their headers, and the reference case: the owner's old Diet sheet, with a
 * row per day of date, calories, protein, carbs, fat, notes, and Workout and Alcohol marks, and
 * sometimes weight, waist and thigh (FR-BACK-06). Detection tolerates case, units in brackets and the
 * usual variations ("Kcal" or "Calories", "Prot"). The old layout maps onto ordinary entries; it
 * doesn't shape the data model.
 */
final class Headers {

    private Headers() {}

    enum Role {
        DATE,
        KCAL,
        PROTEIN,
        CARBS,
        FAT,
        SUGAR,
        FIBRE,
        NOTES,
        WORKOUT,
        ALCOHOL,
        WEIGHT,
        WAIST,
        THIGH,
        UPPER_THIGH,
        MID_THIGH
    }

    private static final Map<String, Role> NAMES = Map.ofEntries(
            Map.entry("date", Role.DATE),
            Map.entry("day", Role.DATE),
            Map.entry("dated", Role.DATE),
            Map.entry("calories", Role.KCAL),
            Map.entry("calorie", Role.KCAL),
            Map.entry("cals", Role.KCAL),
            Map.entry("cal", Role.KCAL),
            Map.entry("kcal", Role.KCAL),
            Map.entry("kcals", Role.KCAL),
            Map.entry("energy", Role.KCAL),
            Map.entry("totalcalories", Role.KCAL),
            Map.entry("totalkcal", Role.KCAL),
            // "kCal in" beside "kCal out", as the old Diet sheet has it.
            Map.entry("kcalin", Role.KCAL),
            Map.entry("caloriesin", Role.KCAL),
            Map.entry("energyin", Role.KCAL),
            Map.entry("protein", Role.PROTEIN),
            Map.entry("prot", Role.PROTEIN),
            Map.entry("pro", Role.PROTEIN),
            Map.entry("carbs", Role.CARBS),
            Map.entry("carb", Role.CARBS),
            Map.entry("carbohydrate", Role.CARBS),
            Map.entry("carbohydrates", Role.CARBS),
            Map.entry("cho", Role.CARBS),
            Map.entry("fat", Role.FAT),
            Map.entry("fats", Role.FAT),
            Map.entry("sugar", Role.SUGAR),
            Map.entry("sugars", Role.SUGAR),
            Map.entry("fibre", Role.FIBRE),
            Map.entry("fiber", Role.FIBRE),
            Map.entry("notes", Role.NOTES),
            Map.entry("note", Role.NOTES),
            Map.entry("comments", Role.NOTES),
            Map.entry("comment", Role.NOTES),
            Map.entry("food", Role.NOTES),
            Map.entry("foods", Role.NOTES),
            Map.entry("meals", Role.NOTES),
            Map.entry("diary", Role.NOTES),
            Map.entry("workout", Role.WORKOUT),
            Map.entry("workouts", Role.WORKOUT),
            Map.entry("gym", Role.WORKOUT),
            Map.entry("exercise", Role.WORKOUT),
            Map.entry("training", Role.WORKOUT),
            Map.entry("trained", Role.WORKOUT),
            Map.entry("alcohol", Role.ALCOHOL),
            Map.entry("alc", Role.ALCOHOL),
            Map.entry("drinks", Role.ALCOHOL),
            Map.entry("booze", Role.ALCOHOL),
            Map.entry("alcoholstd", Role.ALCOHOL),
            Map.entry("stddrinks", Role.ALCOHOL),
            Map.entry("standarddrinks", Role.ALCOHOL),
            Map.entry("weight", Role.WEIGHT),
            Map.entry("wt", Role.WEIGHT),
            Map.entry("bodyweight", Role.WEIGHT),
            Map.entry("weighin", Role.WEIGHT),
            Map.entry("waist", Role.WAIST),
            // A plain thigh header: which site it is depends on the sheet (thighType).
            Map.entry("thigh", Role.THIGH),
            Map.entry("thighs", Role.THIGH),
            Map.entry("thighcircumference", Role.THIGH),
            Map.entry("thighgirth", Role.THIGH),
            Map.entry("upperthigh", Role.UPPER_THIGH),
            Map.entry("upperthighcircumference", Role.UPPER_THIGH),
            Map.entry("midthigh", Role.MID_THIGH),
            Map.entry("midthighcircumference", Role.MID_THIGH));

    private static final Pattern BRACKETS = Pattern.compile("[(\\[]([^)\\]]*)[)\\]]");
    static final Pattern WEEK = Pattern.compile("(?i)^(week|wk|w)\\s*\\d{1,2}$");
    static final Pattern SETS = Pattern.compile("(?i)^\\d+(\\.\\d+)?\\s*(kg|lb|lbs)?\\s*[x×]\\s*\\d+");

    /** What a header means, if it's one we know. */
    static Role role(String header) {
        String key = key(header);
        Role role = NAMES.get(key);
        if (role == null && key.length() > 1 && key.endsWith("g")) {
            role = NAMES.get(key.substring(0, key.length() - 1));
        }
        if (role == null && key.length() > 2 && key.endsWith("kg")) {
            role = NAMES.get(key.substring(0, key.length() - 2));
        }
        if (role == null && key.length() > 2 && (key.endsWith("cm") || key.endsWith("in") || key.endsWith("lb"))) {
            role = NAMES.get(key.substring(0, key.length() - 2));
        }
        return role;
    }

    /** The unit in a header's brackets, such as {@code lb} in "Weight (lb)". */
    static String unit(String header) {
        Matcher m = BRACKETS.matcher(header);
        if (m.find()) {
            String unit = m.group(1).strip().toLowerCase(Locale.ROOT);
            return switch (unit) {
                case "lb", "lbs" -> "lb";
                case "in", "inch", "inches" -> "in";
                case "kg", "cm" -> unit;
                default -> null;
            };
        }
        String key = key(header);
        if (key.endsWith("lb") || key.endsWith("lbs")) {
            return "lb";
        }
        return null;
    }

    private static String key(String header) {
        String h = header == null ? "" : header.toLowerCase(Locale.ROOT);
        h = BRACKETS.matcher(h).replaceAll("");
        return h.replaceAll("[^a-z0-9]", "");
    }

    /**
     * The mapping for the old Diet sheet, when the headers match it: a date and the four macros,
     * plus notes, Workout or Alcohol.
     */
    static Optional<ImportMapping> dietSheet(String sheet, List<String> headers, List<List<String>> rows) {
        Map<Role, String> found = new EnumMap<>(Role.class);
        Map<Role, Integer> index = new EnumMap<>(Role.class);
        for (int i = 0; i < headers.size(); i++) {
            Role role = role(headers.get(i));
            if (role != null && !found.containsKey(role)) {
                found.put(role, headers.get(i));
                index.put(role, i);
            }
        }
        boolean macros = found.keySet().containsAll(List.of(Role.DATE, Role.KCAL, Role.PROTEIN, Role.CARBS, Role.FAT));
        boolean daily =
                found.containsKey(Role.NOTES) || found.containsKey(Role.WORKOUT) || found.containsKey(Role.ALCOHOL);
        if (!macros || !daily) {
            return Optional.empty();
        }
        List<MeasurementColumn> measurements = new ArrayList<>();
        if (found.containsKey(Role.WEIGHT)) {
            measurements.add(new MeasurementColumn(found.get(Role.WEIGHT), "weight", unit(found.get(Role.WEIGHT))));
        }
        if (found.containsKey(Role.WAIST)) {
            measurements.add(new MeasurementColumn(found.get(Role.WAIST), "waist", unit(found.get(Role.WAIST))));
        }
        thigh(found.get(Role.UPPER_THIGH), "upper_thigh").ifPresent(measurements::add);
        thigh(found.get(Role.MID_THIGH), "thigh").ifPresent(measurements::add);
        if (!found.containsKey(Role.UPPER_THIGH) && !found.containsKey(Role.MID_THIGH)) {
            thigh(found.get(Role.THIGH), thighType(headers)).ifPresent(measurements::add);
        }
        List<ActivityColumn> activities = found.containsKey(Role.WORKOUT)
                ? List.of(new ActivityColumn(found.get(Role.WORKOUT), "workout"))
                : List.of();
        AlcoholMeasure alcoholAs = found.containsKey(Role.ALCOHOL)
                ? alcoholMeasure(found.get(Role.ALCOHOL), rows, index.get(Role.ALCOHOL))
                : null;
        return Optional.of(new ImportMapping(
                sheet,
                found.get(Role.DATE),
                null,
                found.get(Role.KCAL),
                found.get(Role.PROTEIN),
                found.get(Role.CARBS),
                found.get(Role.FAT),
                found.get(Role.SUGAR),
                found.get(Role.FIBRE),
                found.get(Role.ALCOHOL),
                alcoholAs,
                found.get(Role.NOTES),
                measurements,
                activities,
                Provenance.PRECISE,
                // The old Diet sheet's macros come from the nutritionist step, which gives sugar apart
                // from the other carbs.
                found.containsKey(Role.SUGAR) ? Boolean.TRUE : null));
    }

    private static Optional<MeasurementColumn> thigh(String header, String typeKey) {
        return Optional.ofNullable(header).map(h -> new MeasurementColumn(h, typeKey, unit(h)));
    }

    /**
     * The measurement type a plain thigh column comes in as (FR-BACK-06). A sheet that works out
     * visceral fat takes the thigh just below the buttock crease, the site that equation uses, so
     * it's upper thigh; otherwise it's mid-thigh, as "thigh" means elsewhere. Either way the mapping
     * shows it, and the person can choose the other.
     */
    static String thighType(List<String> headers) {
        boolean visceral = headers.stream().anyMatch(h -> key(h).contains("visceral"));
        return visceral ? "upper_thigh" : "thigh";
    }

    /**
     * Standard drinks when the header says so, or every value is a number and some aren't just 0 or
     * 1; otherwise a mark.
     */
    private static AlcoholMeasure alcoholMeasure(String header, List<List<String>> rows, int column) {
        String key = header.toLowerCase(Locale.ROOT);
        if (key.contains("std") || key.contains("standard")) {
            return AlcoholMeasure.STD_DRINKS;
        }
        boolean allNumbers = true;
        boolean counts = false;
        for (List<String> row : rows) {
            String v = column < row.size() ? row.get(column).strip() : "";
            if (v.isEmpty()) {
                continue;
            }
            BigDecimal n = Values.number(v);
            if (n == null) {
                allNumbers = false;
                break;
            }
            if (n.compareTo(BigDecimal.ZERO) != 0 && n.compareTo(BigDecimal.ONE) != 0) {
                counts = true;
            }
        }
        return allNumbers && counts ? AlcoholMeasure.STD_DRINKS : AlcoholMeasure.MARK;
    }

    /** Looks like a gym-block grid: week columns, or mostly load-by-reps cells such as "80x8". */
    static boolean gymGrid(List<List<String>> grid) {
        int weeks = 0;
        int sets = 0;
        int filled = 0;
        for (int r = 0; r < Math.min(60, grid.size()); r++) {
            for (String cell : grid.get(r)) {
                if (cell.isBlank()) {
                    continue;
                }
                filled++;
                if (WEEK.matcher(cell.strip()).matches()) {
                    weeks++;
                }
                if (SETS.matcher(cell.strip()).find()) {
                    sets++;
                }
            }
        }
        boolean dated = !grid.isEmpty()
                && grid.stream().limit(10).anyMatch(row -> row.stream().anyMatch(c -> role(c) == Role.DATE));
        return !dated && (weeks >= 2 || (filled >= 20 && sets * 4 >= filled));
    }
}
