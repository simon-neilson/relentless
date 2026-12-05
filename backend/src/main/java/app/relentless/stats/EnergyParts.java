package app.relentless.stats;

import app.relentless.engine.ActiveKcalSource;
import app.relentless.engine.DayInput;
import app.relentless.engine.EngineParams;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.source.DayItems.ActivityItem;
import app.relentless.stats.source.DayItems.FoodItem;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The breakdowns behind Today's energy figures (FR-TRD-08): what the active burn is made of (steps,
 * gym sessions and other activity, device workouts, and the devices' all-day figure) and which
 * counted under {@code activity.activeKcalSource}, and what was eaten, meal by meal. Pure, so it's
 * tested without a database.
 */
final class EnergyParts {

    static final String KCAL = "kcal";

    /** The type of the device's day total entry; any other device activity is a watch workout. */
    static final String DEVICE_DAY = "device_day";

    private EnergyParts() {}

    /** The active burn's parts, with a plain sentence on how they made the figure. */
    record Active(List<BreakdownPart> parts, String summary) {}

    /**
     * @param input the day's inputs, as the energy model reads them
     * @param stepsBurn how the steps became kcal
     * @param items the day's activity entries
     */
    static Active active(
            DayInput input, StepsBurn stepsBurn, Double loggedWorkouts, EngineParams p, List<ActivityItem> items) {
        Double total = input.activeKcal(p);
        if (input.activeOverridden()) {
            return setByHand(total);
        }
        Categories categories = categories(input, loggedWorkouts, p);
        if (categories != null) {
            return added(input, stepsBurn, p, items, total, categories);
        }
        Double device = input.deviceActiveKcal();
        Double steps = input.stepsKcal();
        Double logged = input.loggedActiveKcal();
        boolean deviceDay = items.stream().anyMatch(ActivityItem::device) || device != null;
        ActiveKcalSource source = p.activeKcalSource();
        Counted counted = Counted.by(source, device, steps, logged);

        List<BreakdownPart> parts = new ArrayList<>();
        // Steps first: everyone has them.
        if (steps != null) {
            parts.add(new BreakdownPart("Steps", stepsDetail(stepsBurn, p), r(steps), KCAL, 0, counted.steps()));
        }

        List<ActivityItem> sessions = new ArrayList<>();
        List<ActivityItem> others = new ArrayList<>();
        List<ActivityItem> watchWorkouts = new ArrayList<>();
        for (ActivityItem item : items) {
            if (item.device()) {
                if (!DEVICE_DAY.equals(item.type())) {
                    watchWorkouts.add(item);
                }
            } else if (gym(item)) {
                sessions.add(item);
            } else {
                others.add(item);
            }
        }
        if (logged != null || !sessions.isEmpty() || !others.isEmpty()) {
            loggedParts(parts, logged, sessions, others, deviceDay, counted.logged());
        }
        if (device != null || !watchWorkouts.isEmpty()) {
            deviceParts(parts, device, watchWorkouts, counted.device());
        }
        return new Active(parts, activeSummary(input, source, total));
    }

    private static Active setByHand(Double total) {
        return new Active(
                List.of(new BreakdownPart(
                        "Set by hand",
                        "You changed the day's active burn, so it's this whatever the devices, steps and logged activities say.",
                        r(total),
                        KCAL,
                        0,
                        true)),
                "You set the day's active burn by hand: " + Fmt.kcal(total) + " kcal.");
    }

    /** Which of the three groups counted toward the day's active burn: the sources' own rule (DayInput.activeKcal). */
    private record Counted(boolean device, boolean steps, boolean logged) {

        static Counted by(ActiveKcalSource source, Double device, Double steps, Double logged) {
            if (source == ActiveKcalSource.HIGHEST) {
                Double best = ActiveKcalSource.larger(ActiveKcalSource.larger(device, steps), logged);
                boolean deviceCounts = best != null && device != null && device.equals(best);
                boolean stepsCount = best != null && !deviceCounts && steps != null && steps.equals(best);
                return new Counted(
                        deviceCounts, stepsCount, best != null && !deviceCounts && !stepsCount && logged != null);
            }
            Double chosen = source.pick(device, logged);
            boolean chosenIsDevice = switch (source) {
                case DEVICE -> true;
                case DEVICE_WHEN_AVAILABLE -> device != null;
                default -> false;
            };
            boolean stepsCount = steps != null && (chosen == null || steps > chosen);
            return new Counted(
                    !stepsCount && chosenIsDevice && device != null,
                    stepsCount,
                    !stepsCount && !chosenIsDevice && logged != null);
        }
    }

    /** Workouts and logged activity, then each gym session and other activity under it. */
    private static void loggedParts(
            List<BreakdownPart> parts,
            Double logged,
            List<ActivityItem> sessions,
            List<ActivityItem> others,
            boolean deviceDay,
            boolean counts) {
        parts.add(new BreakdownPart("Workouts and logged activity", null, r(logged), KCAL, 0, counts));
        for (ActivityItem item : sessions) {
            parts.add(new BreakdownPart(item.description(), sessionDetail(item), r(item.kcal()), KCAL, 1, counts));
        }
        for (ActivityItem item : others) {
            boolean steppedAside = deviceDay && "ESTIMATE".equals(item.source());
            parts.add(new BreakdownPart(
                    item.description(),
                    steppedAside ? "Backfilled estimate, left out: your watch has data for the day" : otherDetail(item),
                    r(item.kcal()),
                    KCAL,
                    1,
                    counts && !steppedAside));
        }
    }

    /** The watch and phone's all-day figure, then the workouts they recorded, already in it. */
    private static void deviceParts(
            List<BreakdownPart> parts, Double device, List<ActivityItem> watchWorkouts, boolean counts) {
        parts.add(new BreakdownPart(
                "Watch and phone", "Active calories from Health Connect, all day", r(device), KCAL, 0, counts));
        for (ActivityItem item : watchWorkouts) {
            parts.add(new BreakdownPart(
                    item.description(),
                    minutes(item.durationMin()) + "already in the watch's day total",
                    null,
                    KCAL,
                    1,
                    counts));
        }
    }

    /**
     * Active burn's three categories (Simon, 1 Dec 2026): with resting burn (BMR) they're the four a
     * day's burn is shared out between.
     *
     * @param steps all the day's steps, workouts or not (1 Dec 2026: the overlap is accepted)
     * @param workouts gym sessions, each at its full burn (the larger of the coach's total and what
     *     any device measured), and workouts a device recorded on its own, at theirs. Nothing is taken
     *     off for the resting burn over their minutes, which is counted for the whole day too
     * @param other other logged activity, plus whatever the devices' all-day figure goes past the
     *     rest: movement they saw that nothing else records
     * @param topUp that last part, or 0
     */
    public record Categories(double steps, double workouts, double other, double topUp) {

        public double total() {
            return steps + workouts + other;
        }
    }

    /**
     * The day's active burn in its three categories, under {@code added}: they add up to the figure.
     * Null when the categories don't apply: another source is chosen, the burn was set by hand, or
     * there's nothing to share out.
     *
     * @param loggedWorkouts the logged workouts' kcal (gym sessions and activities of a workout
     *     type), or null
     */
    static Categories categories(DayInput input, Double loggedWorkouts, EngineParams p) {
        if (input == null
                || input.activeOverridden()
                || p.activeKcalSource() != ActiveKcalSource.ADDED
                || input.activeKcal(p) == null) {
            return null;
        }
        double steps = nz(input.stepsKcal());
        double logged = nz(input.loggedActiveKcal());
        // The engine's logged figure holds the workouts; what's left is other activity.
        double sessions = Math.min(nz(loggedWorkouts), logged);
        double workouts = sessions + nz(input.deviceWorkoutsKcal());
        double other = logged - sessions;
        double device = nz(input.deviceActiveKcal());
        double topUp = Math.max(0, device - (steps + workouts + other));
        return new Categories(steps, workouts, other + topUp, topUp);
    }

    private static double nz(Double value) {
        return value == null ? 0 : Math.max(0, value);
    }

    /** Under {@code added}: Steps, Workouts and Other activities, which add up to the active burn. */
    private static Active added(
            DayInput input, StepsBurn stepsBurn, EngineParams p, List<ActivityItem> items, Double total, Categories c) {
        List<ActivityItem> sessions = new ArrayList<>();
        List<ActivityItem> deviceWorkouts = new ArrayList<>();
        List<ActivityItem> others = new ArrayList<>();
        boolean deviceDay = items.stream().anyMatch(ActivityItem::device) || input.deviceActiveKcal() != null;
        for (ActivityItem item : items) {
            if (item.device()) {
                if (!DEVICE_DAY.equals(item.type())) {
                    deviceWorkouts.add(item);
                }
            } else if (item.workout() || gym(item)) {
                sessions.add(item);
            } else {
                others.add(item);
            }
        }

        List<BreakdownPart> parts = new ArrayList<>();
        parts.add(new BreakdownPart(
                "Steps",
                input.stepsKcal() == null ? "No steps counted yet" : stepsDetail(stepsBurn, p),
                r(c.steps()),
                KCAL,
                0,
                true));

        parts.add(new BreakdownPart(
                "Workouts",
                sessions.isEmpty() && deviceWorkouts.isEmpty() ? "None yet" : null,
                r(c.workouts()),
                KCAL,
                0,
                true));
        for (ActivityItem item : sessions) {
            parts.add(new BreakdownPart(item.description(), sessionDetail(item), r(item.kcal()), KCAL, 1, true));
        }
        for (ActivityItem item : deviceWorkouts) {
            String length = minutes(item.durationMin());
            parts.add(new BreakdownPart(
                    item.description(),
                    (length + "recorded by your device").strip(),
                    r(item.watchKcal()),
                    KCAL,
                    1,
                    true));
        }

        parts.add(new BreakdownPart(
                "Other activities",
                others.isEmpty() && c.topUp() <= 0 ? "None yet" : null,
                r(c.other()),
                KCAL,
                0,
                true));
        for (ActivityItem item : others) {
            boolean steppedAside = deviceDay && "ESTIMATE".equals(item.source());
            parts.add(new BreakdownPart(
                    item.description(),
                    steppedAside ? "Backfilled estimate, left out: your watch has data for the day" : otherDetail(item),
                    r(item.kcal()),
                    KCAL,
                    1,
                    !steppedAside));
        }
        if (c.topUp() > 0) {
            parts.add(new BreakdownPart(
                    "More your devices saw",
                    "Your devices measured " + Fmt.kcal(input.deviceActiveKcal())
                            + " kcal active all day, more than steps, workouts and logged activity add up to."
                            + " The difference is movement nothing else records, such as housework",
                    r(c.topUp()),
                    KCAL,
                    1,
                    true));
        }

        String summary = total == null
                ? "Nothing active recorded yet: no steps, device data or logged activity."
                : "Steps " + Fmt.kcal(c.steps()) + " + workouts " + Fmt.kcal(c.workouts()) + " + other activities "
                        + Fmt.kcal(c.other()) + " = " + Fmt.kcal(total) + " kcal."
                        + (c.topUp() > 0
                                ? " Other activities include " + Fmt.kcal(c.topUp())
                                        + " kcal your devices measured beyond the rest."
                                : input.deviceActiveKcal() != null
                                        ? " Your devices' all-day figure, " + Fmt.kcal(input.deviceActiveKcal())
                                                + " kcal, already holds the same steps and workouts, so it isn't added on top."
                                        : "");
        return new Active(parts, summary);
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

    /** 0.5, 0.00038: a rate as set, without trailing zeros. */
    /** A rate per kg, per the body-weight unit: exact per kg, to three figures per lb. */
    private static String perUnit(double perKg) {
        if (!BodyUnit.pounds()) {
            return plain(perKg);
        }
        return java.math.BigDecimal.valueOf(BodyUnit.per(perKg))
                .round(new java.math.MathContext(3))
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String plain(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /**
     * A workout: a session whose type counts as exercise (FR-TRN-41). Any other session's burn is
     * in Other activities, whatever figures it carries.
     */
    private static boolean gym(ActivityItem item) {
        return item.workout();
    }

    static String sessionDetail(ActivityItem item) {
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

    private static String otherDetail(ActivityItem item) {
        String length = minutes(item.durationMin());
        String steps = item.steps() == null ? "" : Fmt.number(item.steps().doubleValue(), 0) + " steps · ";
        String text = (length + steps).strip();
        if (text.endsWith("·")) {
            text = text.substring(0, text.length() - 1).strip();
        }
        return text.isEmpty() ? null : text;
    }

    /** "45 min · " or nothing. */
    private static String minutes(Double durationMin) {
        return durationMin == null || durationMin <= 0 ? "" : Fmt.number(durationMin, 0) + " min · ";
    }

    private static String activeSummary(DayInput input, ActiveKcalSource source, Double total) {
        Double device = input.deviceActiveKcal();
        Double steps = input.stepsKcal();
        Double logged = input.loggedActiveKcal();
        if (total == null) {
            return "Nothing active recorded yet: no steps, device data or logged activity.";
        }
        List<String> named = new ArrayList<>();
        if (steps != null) {
            named.add("your steps' " + Fmt.kcal(steps));
        }
        if (logged != null) {
            named.add("your logged activity's " + Fmt.kcal(logged));
        }
        if (device != null) {
            named.add("your watch's " + Fmt.kcal(device));
        }
        String list = named.size() == 1
                ? named.getFirst()
                : String.join(", ", named.subList(0, named.size() - 1)) + " and " + named.getLast();
        return switch (source) {
            case HIGHEST ->
                named.size() < 2
                        ? "Active burn is " + list + " kcal."
                        : "Your setting is Highest: the largest of " + list
                                + " kcal counts, without adding them up, so it's " + Fmt.kcal(total) + " kcal.";
            default ->
                "Your setting is " + sourceName(source)
                        + ", with your steps as a floor: the burn never shows less than they're worth. So it's "
                        + Fmt.kcal(total) + " kcal.";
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

    /** What was eaten, meal by meal in the order eaten, each meal with its entries and macros. */
    static List<BreakdownPart> food(List<FoodItem> items) {
        Map<String, List<FoodItem>> meals = new LinkedHashMap<>();
        for (FoodItem item : items) {
            meals.computeIfAbsent(item.meal(), k -> new ArrayList<>()).add(item);
        }
        List<BreakdownPart> parts = new ArrayList<>();
        meals.forEach((meal, entries) -> {
            double kcal = entries.stream().mapToDouble(FoodItem::kcal).sum();
            parts.add(new BreakdownPart(
                    mealName(meal),
                    macros(
                            sum(entries, FoodItem::proteinG),
                            sum(entries, FoodItem::carbsG),
                            sum(entries, FoodItem::fatG),
                            sum(entries, FoodItem::alcoholStd)),
                    r(kcal),
                    KCAL,
                    0,
                    null));
            for (FoodItem item : entries) {
                parts.add(new BreakdownPart(
                        item.description(),
                        macros(item.proteinG(), item.carbsG(), item.fatG(), item.alcoholStd()),
                        r(item.kcal()),
                        KCAL,
                        1,
                        null));
            }
        });
        return parts;
    }

    private static Double sum(List<FoodItem> items, java.util.function.Function<FoodItem, Double> field) {
        Double total = null;
        for (FoodItem item : items) {
            Double value = field.apply(item);
            if (value != null) {
                total = (total == null ? 0 : total) + value;
            }
        }
        return total;
    }

    /** "Protein 30 g · carbs 45 g · fat 12 g", leaving out what wasn't given. */
    static String macros(Double protein, Double carbs, Double fat, Double alcohol) {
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

    private static String mealName(String meal) {
        if (meal == null || meal.isEmpty()) {
            return "Other";
        }
        String lower = meal.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    /**
     * How much of the day has gone, 0 to 1, as Today counts it: resting burn builds up evenly from
     * midnight, so on a day still open only this share of it has been burnt. The app works it out
     * the same way (bmrShareAt) to the minute.
     */
    static double dayShare(LocalDate day, ZoneId zone, Instant now) {
        Instant start = day.atStartOfDay(zone).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(zone).toInstant();
        if (!now.isAfter(start)) {
            return 0;
        }
        if (!now.isBefore(end)) {
            return 1;
        }
        return (double) Duration.between(start, now).toSeconds()
                / Duration.between(start, end).toSeconds();
    }

    private static Double r(Double value) {
        return StatsService.round(value);
    }
}
