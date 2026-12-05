package app.relentless.stats;

import app.relentless.engine.ActiveKcalSource;
import app.relentless.engine.EngineParams;
import app.relentless.stats.EnergyParts.Active;
import app.relentless.stats.EnergyParts.Categories;
import app.relentless.stats.EnergyParts.Facts;
import app.relentless.stats.EnergyParts.Line;
import app.relentless.stats.EnergyParts.Sum;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.source.DayItems.ActivityItem;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Says the energy breakdowns' facts in words (FR-TRD-08). {@link EnergyParts} works out which
 * lines there are, their figures and which counted; this turns each line's code into a label and a
 * detail, and the sum into the sentence under the figure. The clients show what it writes.
 */
final class EnergyWords {

    private static final String KCAL = EnergyParts.KCAL;

    private EnergyWords() {}

    /**
     * @param stepsBurn how the steps became kcal, for the steps line's detail
     * @param device the devices' all-day active kcal, for the line on what they saw beyond the rest
     */
    static Active active(Facts facts, StepsBurn stepsBurn, EngineParams p, @Nullable Double device) {
        List<BreakdownPart> parts = new ArrayList<>();
        for (Line line : facts.lines()) {
            parts.add(new BreakdownPart(
                    label(line), detail(line, stepsBurn, p, device), line.kcal(), KCAL, line.level(), line.counts()));
        }
        return new Active(parts, summary(facts.sum()));
    }

    private static String label(Line line) {
        return switch (line.kind()) {
            case SET_BY_HAND -> "Set by hand";
            case STEPS, NO_STEPS -> "Steps";
            case LOGGED -> "Workouts and logged activity";
            case WORKOUTS, NO_WORKOUTS -> "Workouts";
            case OTHER, NO_OTHER -> "Other activities";
            case MORE_SEEN -> "More your devices saw";
            case DEVICE -> "Watch and phone";
            case SESSION, ACTIVITY, LEFT_OUT, WATCH_WORKOUT, DEVICE_WORKOUT ->
                item(line).description();
        };
    }

    private static @Nullable String detail(Line line, StepsBurn stepsBurn, EngineParams p, @Nullable Double device) {
        return switch (line.kind()) {
            case SET_BY_HAND ->
                "You changed the day's active burn, so it's this whatever the devices, steps and logged activities say.";
            case STEPS -> stepsDetail(stepsBurn, p);
            case NO_STEPS -> "No steps counted yet";
            case NO_WORKOUTS, NO_OTHER -> "None yet";
            case LOGGED, WORKOUTS, OTHER -> null;
            case MORE_SEEN ->
                "Your devices measured " + Fmt.kcal(device)
                        + " kcal active all day, more than steps, workouts and logged activity add up to."
                        + " The difference is movement nothing else records, such as housework";
            case DEVICE -> "Active calories from Health Connect, all day";
            case SESSION -> sessionDetail(item(line));
            case ACTIVITY -> otherDetail(item(line));
            case LEFT_OUT -> "Backfilled estimate, left out: your watch has data for the day";
            case WATCH_WORKOUT -> minutes(item(line).durationMin()) + "already in the watch's day total";
            case DEVICE_WORKOUT -> (minutes(item(line).durationMin()) + "recorded by your device").strip();
        };
    }

    private static ActivityItem item(Line line) {
        if (line.item() == null) {
            throw new IllegalStateException("A " + line.kind() + " line is about an entry");
        }
        return line.item();
    }

    /** The sentence under the active burn: how the lines made the figure. */
    static String summary(Sum sum) {
        return switch (sum) {
            case Sum.ByHand byHand -> "You set the day's active burn by hand: " + Fmt.kcal(byHand.total()) + " kcal.";
            case Sum.Nothing nothing -> "Nothing active recorded yet: no steps, device data or logged activity.";
            case Sum.Shared shared -> shared(shared.categories(), shared.total(), shared.device());
            case Sum.Chosen chosen -> chosen(chosen);
        };
    }

    private static String shared(Categories c, double total, @Nullable Double device) {
        return "Steps " + Fmt.kcal(c.steps()) + " + workouts " + Fmt.kcal(c.workouts()) + " + other activities "
                + Fmt.kcal(c.other()) + " = " + Fmt.kcal(total) + " kcal."
                + (c.topUp() > 0
                        ? " Other activities include " + Fmt.kcal(c.topUp())
                                + " kcal your devices measured beyond the rest."
                        : device != null
                                ? " Your devices' all-day figure, " + Fmt.kcal(device)
                                        + " kcal, already holds the same steps and workouts, so it isn't added on top."
                                : "");
    }

    private static String chosen(Sum.Chosen sum) {
        List<String> named = new ArrayList<>();
        if (sum.steps() != null) {
            named.add("your steps' " + Fmt.kcal(sum.steps()));
        }
        if (sum.logged() != null) {
            named.add("your logged activity's " + Fmt.kcal(sum.logged()));
        }
        if (sum.device() != null) {
            named.add("your watch's " + Fmt.kcal(sum.device()));
        }
        String list = named.size() == 1
                ? named.getFirst()
                : String.join(", ", named.subList(0, named.size() - 1)) + " and " + named.getLast();
        return switch (sum.source()) {
            case HIGHEST ->
                named.size() < 2
                        ? "Active burn is " + list + " kcal."
                        : "Your setting is Highest: the largest of " + list
                                + " kcal counts, without adding them up, so it's " + Fmt.kcal(sum.total()) + " kcal.";
            default ->
                "Your setting is " + sourceName(sum.source())
                        + ", with your steps as a floor: the burn never shows less than they're worth. So it's "
                        + Fmt.kcal(sum.total()) + " kcal.";
        };
    }

    private static String sourceName(ActiveKcalSource source) {
        return switch (source) {
            case DEVICE -> "Device";
            case LOGGED -> "Logged";
            case DEVICE_WHEN_AVAILABLE -> "Device when available";
            case ADDED -> "Added";
            case HIGHEST -> "Highest";
        };
    }

    /** "9,000 steps · 5.2 km × 0.5 kcal per km per kg × 90 kg · 12 floors climbed, 29 kcal". */
    static String stepsDetail(StepsBurn b, EngineParams p) {
        if (b == null || b.kcal() == null) {
            return "Your steps worked as calories";
        }
        List<String> parts = new ArrayList<>();
        parts.add(Fmt.number(b.steps(), 0) + " steps");
        // Per the body-weight unit (FR-MEAS-02): per lb and in lb, where it's pounds.
        String unit = BodyUnit.symbol();
        if (b.km() != null) {
            parts.add(Fmt.number(b.km(), 1) + " km × " + perUnit(p.kcalPerKmPerKg()) + " kcal per km per " + unit
                    + " × " + BodyUnit.weight(b.kg(), 1));
        } else {
            parts.add(Fmt.number(b.steps(), 0) + " × " + perUnit(p.kcalPerStepPerKg()) + " kcal per step per " + unit
                    + " × " + BodyUnit.weight(b.kg(), 1));
        }
        if (b.floors() != null) {
            parts.add(Fmt.number(b.floors(), 0) + " floors climbed, " + Fmt.kcal(b.floorsKcal()) + " kcal");
        }
        return String.join(" · ", parts);
    }

    /** A rate per kg, per the body-weight unit: exact per kg (0.5, 0.00038), to three figures per lb. */
    private static String perUnit(double perKg) {
        if (!BodyUnit.pounds()) {
            return BigDecimal.valueOf(perKg).stripTrailingZeros().toPlainString();
        }
        return BigDecimal.valueOf(BodyUnit.per(perKg))
                .round(new MathContext(3))
                .stripTrailingZeros()
                .toPlainString();
    }

    static @Nullable String sessionDetail(ActivityItem item) {
        Double watch = item.watchKcal();
        Double coach = item.coachKcal();
        String coachText = coach == null ? null : "Coach: " + Fmt.kcal(coach) + " from your sets";
        if (watch != null && coach != null) {
            return coachText + ". Your devices measured " + Fmt.kcal(watch) + ". The larger counts";
        }
        if (coach != null) {
            return coachText;
        }
        if (watch != null) {
            return "Measured by your devices";
        }
        if ("LEARNED".equals(item.kcalSource()) || "DEFAULT".equals(item.kcalSource())) {
            return minutes(item.durationMin()) + "from the session's length, until the coach's estimate arrives";
        }
        return minutes(item.durationMin()).isEmpty()
                ? null
                : minutes(item.durationMin()).strip();
    }

    private static @Nullable String otherDetail(ActivityItem item) {
        String length = minutes(item.durationMin());
        String steps = item.steps() == null ? "" : Fmt.number(item.steps().doubleValue(), 0) + " steps · ";
        String text = (length + steps).strip();
        if (text.endsWith("·")) {
            text = text.substring(0, text.length() - 1).strip();
        }
        return text.isEmpty() ? null : text;
    }

    /** "45 min · " or nothing. */
    private static String minutes(@Nullable Double durationMin) {
        return durationMin == null || durationMin <= 0 ? "" : Fmt.number(durationMin, 0) + " min · ";
    }

    /** "Protein 30 g · carbs 45 g · fat 12 g", leaving out what wasn't given. */
    static @Nullable String macros(
            @Nullable Double protein, @Nullable Double carbs, @Nullable Double fat, @Nullable Double alcohol) {
        List<String> parts = new ArrayList<>();
        if (protein != null) {
            parts.add("protein " + Fmt.number(protein, 0) + " g");
        }
        if (carbs != null) {
            parts.add("carbs " + Fmt.number(carbs, 0) + " g");
        }
        if (fat != null) {
            parts.add("fat " + Fmt.number(fat, 0) + " g");
        }
        if (alcohol != null && alcohol > 0) {
            parts.add("alcohol " + Fmt.number(alcohol, 1) + " std drinks");
        }
        if (parts.isEmpty()) {
            return null;
        }
        String text = String.join(" · ", parts);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** The meal as it's named: "Breakfast", or "Other" with none. */
    static String mealName(@Nullable String meal) {
        if (meal == null || meal.isEmpty()) {
            return "Other";
        }
        String lower = meal.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
