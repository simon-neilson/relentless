package app.relentless.imports;

import app.relentless.drafts.DraftService.NewItem;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntrySource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Fits an import around what's already logged on the same days, from any source, so nothing counts
 * twice (FR-BACK-06):
 *
 * <ul>
 *   <li>A measurement on a day that already has the same reading (within a type's tolerance) is
 *       left out. One that differs wins, as the file is the record kept by hand: the logged reading
 *       is excluded when the item is saved, and Undo brings it back.
 *   <li>Food on a day that already has food: the larger total wins. When the import's total is
 *       larger, only the difference comes in, as one entry with the macros scaled to it.
 *   <li>A Workout mark on a day with a gym session is left out.
 * </ul>
 */
final class Reconciler {

    private Reconciler() {}

    /** How far apart two readings can be and still count as the same, by type. */
    private static final Map<String, BigDecimal> TOLERANCE = Map.of(
            "weight", new BigDecimal("0.3"),
            "waist", new BigDecimal("0.5"),
            "waist_midpoint", new BigDecimal("0.5"),
            "thigh", new BigDecimal("0.5"),
            "upper_thigh", new BigDecimal("0.5"));

    /** Mismatched readings named in a note, at most. */
    private static final int MAX_LISTED = 5;

    static final String REMAINDER = "Daily total (imported), the rest";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    record Result(List<NewItem> items, List<String> notes) {}

    static Result reconcile(List<NewItem> proposed, List<Entry> existing) {
        List<String> notes = new ArrayList<>();
        List<Entry> present =
                existing.stream().filter(e -> !e.deleted() && !e.excluded()).toList();
        List<NewItem> kept = withoutRepeatedWorkouts(proposed, present, notes);
        kept = withoutRepeatedMeasurements(kept, present, notes);
        kept = largerFoodWins(kept, present, notes);
        return new Result(kept, notes);
    }

    private static List<NewItem> withoutRepeatedWorkouts(
            List<NewItem> proposed, List<Entry> present, List<String> notes) {
        Set<LocalDate> sessions = present.stream()
                .filter(e -> e.kind() == EntryKind.ACTIVITY && e.source() == EntrySource.WORKOUT)
                .map(Entry::occurredOn)
                .collect(Collectors.toSet());
        List<NewItem> kept = proposed.stream()
                .filter(i -> !(isWorkoutMark(i) && sessions.contains(i.entry().occurredOn())))
                .toList();
        int left = proposed.size() - kept.size();
        if (left > 0) {
            notes.add(count(left, "Workout mark was", "Workout marks were")
                    + " left out because a gym session is already logged that day.");
        }
        return kept;
    }

    private static List<NewItem> withoutRepeatedMeasurements(
            List<NewItem> proposed, List<Entry> present, List<String> notes) {
        Map<String, List<Entry>> logged = new LinkedHashMap<>();
        for (Entry e : present) {
            if (e.kind() == EntryKind.MEASUREMENT && e.measurement() != null) {
                logged.computeIfAbsent(key(e.occurredOn(), e.measurement().typeKey()), k -> new ArrayList<>())
                        .add(e);
            }
        }
        Map<String, Integer> same = new TreeMap<>();
        Map<String, List<String>> replaced = new TreeMap<>();
        List<NewItem> kept = new ArrayList<>();
        for (NewItem item : proposed) {
            EntryInput in = item.entry();
            if (in.kind() != EntryKind.MEASUREMENT || in.measurement() == null) {
                kept.add(item);
                continue;
            }
            String type = in.measurement().typeKey();
            List<Entry> there = logged.getOrDefault(key(in.occurredOn(), type), List.of());
            if (there.isEmpty()) {
                kept.add(item);
                continue;
            }
            BigDecimal mine = in.measurement().value();
            BigDecimal tolerance = TOLERANCE.getOrDefault(type, BigDecimal.ZERO);
            boolean comparable = mine != null
                    && there.stream()
                            .allMatch(e -> e.measurement().value() != null
                                    && (in.measurement().unit() == null
                                            || in.measurement()
                                                    .unit()
                                                    .equalsIgnoreCase(
                                                            e.measurement().unit())));
            boolean agrees = !comparable
                    || there.stream()
                            .anyMatch(e ->
                                    mine.subtract(e.measurement().value()).abs().compareTo(tolerance) <= 0);
            if (agrees) {
                // The same reading, already logged: it stays and the file's is left out.
                same.merge(type, 1, Integer::sum);
                continue;
            }
            // The file's reading wins; what's logged that day is excluded when it's saved.
            String logged1 = there.stream()
                    .map(e -> plain(e.measurement().value())
                            + (e.measurement().unit() == null
                                    ? ""
                                    : " " + e.measurement().unit()))
                    .distinct()
                    .collect(Collectors.joining(" and "));
            kept.add(new NewItem(
                    in,
                    item.sourceRef(),
                    "Replaces the " + logged1 + " already logged, which is hidden when this is saved",
                    there.stream().map(Entry::id).toList()));
            replaced.computeIfAbsent(type, k -> new ArrayList<>())
                    .add(DAY.format(in.occurredOn()) + " (" + logged1 + " becomes " + plain(mine) + ")");
        }
        same.forEach((type, n) -> notes.add(count(n, type + " reading was", type + " readings were")
                + " left out because " + (n == 1 ? "that day already has it" : "those days already have them")
                + "."));
        replaced.forEach((type, days) -> notes.add(count(days.size(), type + " reading", type + " readings")
                + " from the file replace" + (days.size() == 1 ? "s" : "") + " a different one already logged,"
                + " which is hidden when saved and comes back with Undo: "
                + String.join("; ", days.subList(0, Math.min(MAX_LISTED, days.size())))
                + (days.size() > MAX_LISTED ? "; and " + (days.size() - MAX_LISTED) + " more." : ".")));
        return kept;
    }

    private static String key(LocalDate day, String type) {
        return day + "|" + type;
    }

    private static List<NewItem> largerFoodWins(List<NewItem> proposed, List<Entry> present, List<String> notes) {
        Map<LocalDate, BigDecimal> logged = present.stream()
                .filter(e -> e.kind() == EntryKind.FOOD && e.food() != null)
                .collect(Collectors.groupingBy(
                        Entry::occurredOn,
                        Collectors.reducing(
                                BigDecimal.ZERO, e -> orZero(e.food().kcal()), BigDecimal::add)));
        Map<LocalDate, List<NewItem>> food = proposed.stream()
                .filter(i -> i.entry().kind() == EntryKind.FOOD && i.entry().food() != null)
                .collect(Collectors.groupingBy(i -> i.entry().occurredOn(), TreeMap::new, Collectors.toList()));
        int smaller = 0;
        int topped = 0;
        List<NewItem> kept = new ArrayList<>(proposed);
        for (Map.Entry<LocalDate, List<NewItem>> day : food.entrySet()) {
            BigDecimal already = logged.getOrDefault(day.getKey(), BigDecimal.ZERO);
            if (already.signum() <= 0) {
                continue;
            }
            List<NewItem> mine = day.getValue();
            kept.removeAll(mine);
            BigDecimal total = sum(mine, FoodFields::kcal);
            if (total.compareTo(already) <= 0) {
                smaller++;
                continue;
            }
            topped++;
            kept.add(remainder(day.getKey(), mine, total, already));
        }
        if (smaller > 0) {
            notes.add(count(smaller, "day's", "days'")
                    + " food was left out because more was already logged "
                    + (smaller == 1 ? "that day." : "on those days."));
        }
        if (topped > 0) {
            notes.add(count(topped, "day", "days")
                    + " already had less food logged than the file's total, so only the difference comes in.");
        }
        return kept;
    }

    /** One entry for what the file has beyond what's logged, with its macros scaled down to match. */
    private static NewItem remainder(LocalDate date, List<NewItem> mine, BigDecimal total, BigDecimal already) {
        BigDecimal rest = total.subtract(already);
        BigDecimal share = rest.divide(total, 6, RoundingMode.HALF_UP);
        NewItem first = mine.getFirst();
        List<String> assumptions = new ArrayList<>();
        assumptions.add("The file's total was " + kcal(total) + " kcal and " + kcal(already)
                + " kcal was already logged, so this is the other " + kcal(rest) + " kcal.");
        if (first.entry().assumptions() != null) {
            assumptions.addAll(first.entry().assumptions());
        }
        FoodFields food = new FoodFields(
                first.entry().food().mealSlot(),
                null,
                null,
                rest.setScale(1, RoundingMode.HALF_UP),
                scaled(mine, FoodFields::proteinG, share),
                scaled(mine, FoodFields::carbsG, share),
                scaled(mine, FoodFields::fatG, share),
                scaled(mine, FoodFields::sugarG, share),
                scaled(mine, FoodFields::fibreG, share),
                scaled(mine, FoodFields::alcoholStd, share),
                null);
        EntryInput in = first.entry();
        return new NewItem(
                new EntryInput(
                        EntryKind.FOOD,
                        date,
                        null,
                        REMAINDER,
                        in.provenance(),
                        in.confidence(),
                        assumptions.subList(0, Math.min(10, assumptions.size())),
                        food,
                        null,
                        null),
                first.sourceRef(),
                "The rest of the day's total, beyond what's already logged");
    }

    private static BigDecimal scaled(List<NewItem> items, Function<FoodFields, BigDecimal> field, BigDecimal share) {
        boolean any = items.stream().map(i -> field.apply(i.entry().food())).anyMatch(Objects::nonNull);
        return any ? sum(items, field).multiply(share).setScale(1, RoundingMode.HALF_UP) : null;
    }

    private static BigDecimal sum(List<NewItem> items, Function<FoodFields, BigDecimal> field) {
        return items.stream().map(i -> orZero(field.apply(i.entry().food()))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static boolean isWorkoutMark(NewItem item) {
        return item.entry().kind() == EntryKind.ACTIVITY
                && item.entry().activity() != null
                && "workout".equals(item.entry().activity().type());
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String kcal(BigDecimal value) {
        return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value.setScale(0, RoundingMode.HALF_UP));
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
