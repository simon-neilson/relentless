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
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The breakdowns behind Today's energy figures (FR-TRD-08): what the active burn is made of (steps,
 * gym sessions and other activity, device workouts, and the devices' all-day figure) and which
 * counted under {@code activity.activeKcalSource}, and what was eaten, meal by meal. Pure, so it's
 * tested without a database. It works out facts (a line's code and its figures); {@link
 * EnergyWords} turns them into the words the clients show.
 */
final class EnergyParts {

    static final String KCAL = "kcal";

    /** The type of the device's day total entry; any other device activity is a watch workout. */
    static final String DEVICE_DAY = "device_day";

    private EnergyParts() {}

    /** The active burn's parts, with a plain sentence on how they made the figure. */
    record Active(List<BreakdownPart> parts, String summary) {}

    /**
     * What one line of the active burn's breakdown is. A code, not words: {@link EnergyWords} says
     * each one.
     */
    enum Kind {
        /** The day's active burn, set by hand. */
        SET_BY_HAND,
        /** All the day's steps, as kcal. */
        STEPS,
        /** Steps, under {@code added}, when none were counted. */
        NO_STEPS,
        /** Workouts and logged activity together, with each under it. */
        LOGGED,
        /** Workouts, under {@code added}. */
        WORKOUTS,
        /** Workouts, under {@code added}, when there are none. */
        NO_WORKOUTS,
        /** Other activities, under {@code added}. */
        OTHER,
        /** Other activities, under {@code added}, when there are none. */
        NO_OTHER,
        /** What the devices measured beyond the rest, under {@code added}. */
        MORE_SEEN,
        /** A logged workout. */
        SESSION,
        /** Another logged activity. */
        ACTIVITY,
        /** A backfilled estimate left out because a device has data for the day. */
        LEFT_OUT,
        /** The watch and phone's all-day figure. */
        DEVICE,
        /** A workout the watch recorded, already in its day total. */
        WATCH_WORKOUT,
        /** A workout a device recorded on its own, under {@code added}. */
        DEVICE_WORKOUT
    }

    /**
     * One line of the breakdown, as facts.
     *
     * @param item the entry the line is about, for the lines that are about one
     * @param kcal the line's figure, rounded
     * @param level 0 for a group, 1 for an entry under it
     * @param counts whether it counted toward the day's active burn
     */
    record Line(
            Kind kind,
            @Nullable ActivityItem item,
            @Nullable Double kcal,
            int level,
            boolean counts) {

        static Line group(Kind kind, @Nullable Double kcal, boolean counts) {
            return new Line(kind, null, r(kcal), 0, counts);
        }

        static Line entry(Kind kind, ActivityItem item, @Nullable Double kcal, boolean counts) {
            return new Line(kind, item, r(kcal), 1, counts);
        }
    }

    /** How the lines made the day's active burn, as facts; {@link EnergyWords} says it. */
    sealed interface Sum {

        /** Set by hand. */
        record ByHand(@Nullable Double total) implements Sum {}

        /** Nothing active recorded. */
        record Nothing() implements Sum {}

        /** Under {@code added}: the three categories add up to the total. */
        record Shared(
                Categories categories,
                double total,
                @Nullable Double device) implements Sum {}

        /** Any other source: what each group came to, and the total the source's rule chose. */
        record Chosen(
                ActiveKcalSource source,
                double total,
                @Nullable Double steps,
                @Nullable Double logged,
                @Nullable Double device)
                implements Sum {}
    }

    /** The active burn's breakdown as facts: its lines, and how they made the figure. */
    record Facts(List<Line> lines, Sum sum) {}

    /**
     * @param input the day's inputs, as the energy model reads them
     * @param stepsBurn how the steps became kcal
     * @param items the day's activity entries
     */
    static Active active(
            DayInput input, StepsBurn stepsBurn, Double loggedWorkouts, EngineParams p, List<ActivityItem> items) {
        return EnergyWords.active(facts(input, loggedWorkouts, p, items), stepsBurn, p, input.deviceActiveKcal());
    }

    /** The active burn's breakdown, as facts: which lines, their figures, and which counted. */
    static Facts facts(DayInput input, Double loggedWorkouts, EngineParams p, List<ActivityItem> items) {
        Double total = input.activeKcal(p);
        if (input.activeOverridden()) {
            return new Facts(List.of(Line.group(Kind.SET_BY_HAND, total, true)), new Sum.ByHand(total));
        }
        Categories categories = categories(input, loggedWorkouts, p);
        if (categories != null) {
            return added(input, items, total, categories);
        }
        Double device = input.deviceActiveKcal();
        Double steps = input.stepsKcal();
        Double logged = input.loggedActiveKcal();
        boolean deviceDay = items.stream().anyMatch(ActivityItem::device) || device != null;
        ActiveKcalSource source = p.activeKcalSource();
        Counted counted = Counted.by(source, device, steps, logged);

        List<Line> lines = new ArrayList<>();
        // Steps first: everyone has them.
        if (steps != null) {
            lines.add(Line.group(Kind.STEPS, steps, counted.steps()));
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
            loggedLines(lines, logged, sessions, others, deviceDay, counted.logged());
        }
        if (device != null || !watchWorkouts.isEmpty()) {
            lines.add(Line.group(Kind.DEVICE, device, counted.device()));
            for (ActivityItem item : watchWorkouts) {
                lines.add(Line.entry(Kind.WATCH_WORKOUT, item, null, counted.device()));
            }
        }
        Sum sum = total == null ? new Sum.Nothing() : new Sum.Chosen(source, total, steps, logged, device);
        return new Facts(lines, sum);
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
    private static void loggedLines(
            List<Line> lines,
            Double logged,
            List<ActivityItem> sessions,
            List<ActivityItem> others,
            boolean deviceDay,
            boolean counts) {
        lines.add(Line.group(Kind.LOGGED, logged, counts));
        for (ActivityItem item : sessions) {
            lines.add(Line.entry(Kind.SESSION, item, item.kcal(), counts));
        }
        for (ActivityItem item : others) {
            lines.add(other(item, deviceDay, counts));
        }
    }

    /** Another logged activity, or a backfilled estimate stepping aside for the device's data. */
    private static Line other(ActivityItem item, boolean deviceDay, boolean counts) {
        boolean steppedAside = deviceDay && "ESTIMATE".equals(item.source());
        return Line.entry(steppedAside ? Kind.LEFT_OUT : Kind.ACTIVITY, item, item.kcal(), counts && !steppedAside);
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
    private static Facts added(DayInput input, List<ActivityItem> items, Double total, Categories c) {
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

        List<Line> lines = new ArrayList<>();
        lines.add(Line.group(input.stepsKcal() == null ? Kind.NO_STEPS : Kind.STEPS, c.steps(), true));
        lines.add(Line.group(
                sessions.isEmpty() && deviceWorkouts.isEmpty() ? Kind.NO_WORKOUTS : Kind.WORKOUTS, c.workouts(), true));
        for (ActivityItem item : sessions) {
            lines.add(Line.entry(Kind.SESSION, item, item.kcal(), true));
        }
        for (ActivityItem item : deviceWorkouts) {
            lines.add(Line.entry(Kind.DEVICE_WORKOUT, item, item.watchKcal(), true));
        }
        lines.add(Line.group(others.isEmpty() && c.topUp() <= 0 ? Kind.NO_OTHER : Kind.OTHER, c.other(), true));
        for (ActivityItem item : others) {
            lines.add(other(item, deviceDay, true));
        }
        if (c.topUp() > 0) {
            lines.add(new Line(Kind.MORE_SEEN, null, r(c.topUp()), 1, true));
        }
        Sum sum = total == null ? new Sum.Nothing() : new Sum.Shared(c, total, input.deviceActiveKcal());
        return new Facts(lines, sum);
    }

    /**
     * A workout: a session whose type counts as exercise (FR-TRN-41). Any other session's burn is
     * in Other activities, whatever figures it carries.
     */
    private static boolean gym(ActivityItem item) {
        return item.workout();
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
                    EnergyWords.mealName(meal),
                    EnergyWords.macros(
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
                        EnergyWords.macros(item.proteinG(), item.carbsG(), item.fatG(), item.alcoholStd()),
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
