package app.relentless.imports;

import app.relentless.drafts.DraftService.NewItem;
import app.relentless.imports.ImportsApi.ActivityColumn;
import app.relentless.imports.ImportsApi.ImportMapping;
import app.relentless.imports.ImportsApi.MeasurementColumn;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.logging.EntryKind;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Turns mapped rows into days, and days into entries, in code: no AI (FR-BACK-06, P2). A day's
 * total becomes one food entry with the notes kept as its assumptions; measurement columns become
 * measurements; a Workout mark becomes a workout with no calories; alcohol goes on the total as
 * standard drinks when the sheet counts them, otherwise in the notes.
 */
final class ImportRows {

    static final String DAILY_TOTAL = "Daily total (imported)";
    private static final int MAX_ASSUMPTION = 200;
    private static final int MAX_ASSUMPTIONS = 10;

    private ImportRows() {}

    record Measure(String typeKey, BigDecimal value, String unit) {}

    record Mark(String type, String value) {}

    /** One day as the sheet has it. */
    record Day(
            LocalDate date,
            String sourceRef,
            BigDecimal kcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd,
            String alcoholNote,
            String notes,
            List<Measure> measurements,
            List<Mark> activities) {

        boolean hasNotes() {
            return notes != null && !notes.isBlank();
        }

        boolean isEmpty() {
            return kcal == null && !hasNotes() && measurements.isEmpty() && activities.isEmpty();
        }
    }

    /** @param undated rows whose date couldn't be read */
    record Read(List<Day> days, int undated) {}

    /** Reads every row with the mapping. Rows without a readable date are counted and left out. */
    static Read read(ImportMapping mapping, List<String> headers, List<List<String>> rows) {
        int date = headers.indexOf(mapping.dateColumn());
        List<Day> days = new ArrayList<>();
        int undated = 0;
        for (List<String> row : rows) {
            LocalDate day = Values.date(cell(row, date), mapping.dateFormat());
            if (day == null) {
                if (row.stream().anyMatch(c -> !c.isBlank())) {
                    undated++;
                }
                continue;
            }
            List<Measure> measures = new ArrayList<>();
            for (MeasurementColumn m : list(mapping.measurements())) {
                BigDecimal value = Values.number(cell(row, headers.indexOf(m.column())));
                if (value != null && value.signum() > 0) {
                    measures.add(new Measure(m.typeKey(), value, m.unit()));
                }
            }
            List<Mark> marks = new ArrayList<>();
            for (ActivityColumn a : list(mapping.activities())) {
                String value = cell(row, headers.indexOf(a.column()));
                if (Values.marked(value)) {
                    marks.add(new Mark(a.type(), value.strip()));
                }
            }
            BigDecimal alcoholStd = null;
            String alcoholNote = null;
            String alcohol = cell(row, index(headers, mapping.alcohol()));
            if (Values.marked(alcohol)) {
                BigDecimal drinks = Values.number(alcohol);
                if (mapping.alcoholAs() == AlcoholMeasure.STD_DRINKS && drinks != null) {
                    alcoholStd = drinks;
                } else {
                    alcoholNote = Values.plainMark(alcohol) ? "Alcohol" : "Alcohol: " + alcohol.strip();
                }
            }
            String notes = cell(row, index(headers, mapping.notes())).strip();
            BigDecimal carbs = amount(row, headers, mapping.carbsG());
            BigDecimal sugar = amount(row, headers, mapping.sugarG());
            if (Boolean.TRUE.equals(mapping.carbsExcludeSugar()) && carbs != null && sugar != null) {
                // Carbs here include sugar, as on a label (FoodEnergy).
                carbs = carbs.add(sugar);
            }
            BigDecimal kcal = amount(row, headers, mapping.kcal());
            BigDecimal protein = amount(row, headers, mapping.proteinG());
            BigDecimal fat = amount(row, headers, mapping.fatG());
            BigDecimal fibre = amount(row, headers, mapping.fibreG());
            if (kcal != null
                    && kcal.signum() == 0
                    && Stream.of(protein, carbs, fat, sugar, fibre, alcoholStd)
                            .allMatch(v -> v == null || v.signum() == 0)) {
                // A sheet that works out its own totals shows 0 on a day nobody wrote food down. That's
                // a gap to estimate, not a day without food.
                kcal = null;
            }
            days.add(new Day(
                    day,
                    Values.sourceRef(day, row, date),
                    kcal,
                    protein,
                    carbs,
                    fat,
                    sugar,
                    fibre,
                    alcoholStd,
                    alcoholNote,
                    notes.isEmpty() ? null : notes,
                    List.copyOf(measures),
                    List.copyOf(marks)));
        }
        return new Read(days, undated);
    }

    /**
     * Days with the same date joined into one, for itemising. A single row keeps its own reference;
     * joined rows get one made from theirs.
     */
    static List<Day> byDate(List<Day> days) {
        Map<LocalDate, List<Day>> grouped = new LinkedHashMap<>();
        days.forEach(
                d -> grouped.computeIfAbsent(d.date(), k -> new ArrayList<>()).add(d));
        List<Day> out = new ArrayList<>();
        grouped.forEach((date, same) -> {
            if (same.size() == 1) {
                out.add(same.getFirst());
                return;
            }
            String ref = "import:"
                    + Values.sha256(
                            String.join(",", same.stream().map(Day::sourceRef).toList())
                                    .getBytes(StandardCharsets.UTF_8));
            String notes = String.join(
                    "\n", same.stream().map(Day::notes).filter(Objects::nonNull).toList());
            out.add(new Day(
                    date,
                    ref,
                    first(same, Day::kcal),
                    first(same, Day::proteinG),
                    first(same, Day::carbsG),
                    first(same, Day::fatG),
                    first(same, Day::sugarG),
                    first(same, Day::fibreG),
                    first(same, Day::alcoholStd),
                    same.stream()
                            .map(Day::alcoholNote)
                            .filter(Objects::nonNull)
                            .findFirst()
                            .orElse(null),
                    notes.isBlank() ? null : notes,
                    same.stream().flatMap(d -> d.measurements().stream()).toList(),
                    same.stream().flatMap(d -> d.activities().stream()).toList()));
        });
        return out;
    }

    /** The day's entries as daily totals: the total, measurements and activities. */
    static List<NewItem> dailyTotals(Day day, Provenance provenance) {
        List<NewItem> items = new ArrayList<>();
        NewItem total = dailyTotal(day, provenance);
        if (total != null) {
            items.add(total);
        }
        items.addAll(measurementsAndActivities(day));
        return items;
    }

    /** The day's total as one food entry, with its notes kept; null when the sheet gives no calories. */
    static NewItem dailyTotal(Day day, Provenance provenance) {
        if (day.kcal() == null) {
            return null;
        }
        List<String> assumptions = new ArrayList<>();
        if (day.alcoholNote() != null) {
            assumptions.add(clip(day.alcoholNote(), MAX_ASSUMPTION));
        }
        assumptions.addAll(chunks(day.notes(), MAX_ASSUMPTIONS - assumptions.size()));
        EntryInput entry = new EntryInput(
                EntryKind.FOOD,
                day.date(),
                null,
                DAILY_TOTAL,
                provenance == null ? Provenance.PRECISE : provenance,
                null,
                assumptions.isEmpty() ? null : assumptions,
                new FoodFields(
                        MealSlot.SNACK,
                        null,
                        null,
                        day.kcal(),
                        day.proteinG(),
                        day.carbsG(),
                        day.fatG(),
                        day.sugarG(),
                        day.fibreG(),
                        day.alcoholStd(),
                        null),
                null,
                null);
        return new NewItem(entry, day.sourceRef(), "The day's total from the sheet");
    }

    /** Measurements and marked activities, which come in the same way in either mode. */
    static List<NewItem> measurementsAndActivities(Day day) {
        List<NewItem> items = new ArrayList<>();
        for (Measure m : day.measurements()) {
            items.add(new NewItem(
                    new EntryInput(
                            EntryKind.MEASUREMENT,
                            day.date(),
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            new MeasurementFields(m.typeKey(), m.value(), null, null, m.unit(), null)),
                    day.sourceRef(),
                    null));
        }
        for (Mark a : day.activities()) {
            String label = label(a.type()) + " (imported)";
            String description = Values.plainMark(a.value()) ? label : clip(label + ": " + a.value(), 200);
            items.add(new NewItem(
                    new EntryInput(
                            EntryKind.ACTIVITY,
                            day.date(),
                            null,
                            description,
                            null,
                            null,
                            null,
                            null,
                            new ActivityFields(a.type(), null, null, null, null, null),
                            null),
                    day.sourceRef(),
                    "Marked on the sheet"));
        }
        return items;
    }

    /** Notes split at word breaks into pieces that fit an assumption, at most {@code max} of them. */
    static List<String> chunks(String notes, int max) {
        List<String> out = new ArrayList<>();
        if (notes == null || notes.isBlank() || max <= 0) {
            return out;
        }
        String rest = notes.strip().replaceAll("\\s+", " ");
        while (!rest.isEmpty() && out.size() < max) {
            if (rest.length() <= MAX_ASSUMPTION) {
                out.add(rest);
                rest = "";
                break;
            }
            int cut = rest.lastIndexOf(' ', MAX_ASSUMPTION - 1);
            if (cut < MAX_ASSUMPTION / 2) {
                cut = MAX_ASSUMPTION - 1;
            }
            out.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            String last = out.removeLast();
            out.add(clip(last + " " + rest, MAX_ASSUMPTION));
        }
        return out;
    }

    static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private static String label(String type) {
        String words = type.replace('_', ' ');
        return words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
    }

    private static BigDecimal amount(List<String> row, List<String> headers, String column) {
        BigDecimal n = Values.number(cell(row, index(headers, column)));
        return n == null || n.signum() < 0 ? null : n;
    }

    private static BigDecimal first(List<Day> days, java.util.function.Function<Day, BigDecimal> field) {
        return days.stream().map(field).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static int index(List<String> headers, String column) {
        return column == null ? -1 : headers.indexOf(column);
    }

    private static String cell(List<String> row, int index) {
        return index < 0 || index >= row.size() || row.get(index) == null ? "" : row.get(index);
    }

    private static <T> List<T> list(List<T> values) {
        return values == null ? List.of() : values;
    }
}
