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
    static Active active(DayInput input, StepsBurn stepsBurn, EngineParams p, List<ActivityItem> items) {
        Double total = input.activeKcal(p);
        if (input.activeOverridden()) {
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
        Double device = input.deviceActiveKcal();
        Double steps = input.stepsKcal();
        Double logged = input.loggedActiveKcal();
        Double deviceWorkouts = input.deviceWorkoutsKcal();
        boolean deviceDay = items.stream().anyMatch(ActivityItem::device) || device != null;

        // Which counted: the sources' own rule (DayInput.activeKcal), group by group.
        ActiveKcalSource source = p.activeKcalSource();
        boolean deviceCounts;
        boolean stepsCount;
        boolean loggedCounts;
        boolean deviceWorkoutsCount = false;
        switch (source) {
            case ADDED -> {
                Double added = input.addedKcal();
                deviceCounts = device != null && (added == null || device > added);
                stepsCount = !deviceCounts && steps != null;
                loggedCounts = !deviceCounts && logged != null;
                deviceWorkoutsCount = !deviceCounts && deviceWorkouts != null;
            }
            case HIGHEST -> {
                Double best = ActiveKcalSource.larger(ActiveKcalSource.larger(device, steps), logged);
                deviceCounts = best != null && device != null && device.equals(best);
                stepsCount = best != null && !deviceCounts && steps != null && steps.equals(best);
                loggedCounts = best != null && !deviceCounts && !stepsCount && logged != null;
            }
            default -> {
                Double chosen = source.pick(device, logged);
                boolean chosenIsDevice = switch (source) {
                    case DEVICE -> true;
                    case DEVICE_WHEN_AVAILABLE -> device != null;
                    default -> false;
                };
                stepsCount = steps != null && (chosen == null || steps > chosen);
                deviceCounts = !stepsCount && chosenIsDevice && device != null;
                loggedCounts = !stepsCount && !chosenIsDevice && logged != null;
            }
        }

        List<BreakdownPart> parts = new ArrayList<>();
        // Steps first: everyone has them.
        if (steps != null) {
            parts.add(new BreakdownPart("Steps", stepsDetail(stepsBurn, p), r(steps), KCAL, 0, stepsCount));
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
            parts.add(new BreakdownPart(
                    sessions.isEmpty() ? "Logged activity" : "Gym sessions and logged activity",
                    null,
                    r(logged),
                    KCAL,
                    0,
                    loggedCounts));
            for (ActivityItem item : sessions) {
                parts.add(new BreakdownPart(
                        item.description(), sessionDetail(item), r(item.kcal()), KCAL, 1, loggedCounts));
            }
            for (ActivityItem item : others) {
                boolean steppedAside = deviceDay && "ESTIMATE".equals(item.source());
                parts.add(new BreakdownPart(
                        item.description(),
                        steppedAside
                                ? "Backfilled estimate, left out: your watch has data for the day"
                                : otherDetail(item),
                        r(item.kcal()),
                        KCAL,
                        1,
                        loggedCounts && !steppedAside));
            }
        }

        if (source == ActiveKcalSource.ADDED) {
            if (!watchWorkouts.isEmpty() || deviceWorkouts != null) {
                parts.add(new BreakdownPart(
                        "Workouts your devices recorded",
                        "Their own burn; their steps are left out of Steps",
                        r(deviceWorkouts),
                        KCAL,
                        0,
                        deviceWorkoutsCount));
                for (ActivityItem item : watchWorkouts) {
                    parts.add(new BreakdownPart(
                            item.description(),
                            minutes(item.durationMin()).isEmpty()
                                    ? null
                                    : minutes(item.durationMin()).strip(),
                            r(item.watchKcal()),
                            KCAL,
                            1,
                            deviceWorkoutsCount));
                }
            }
            if (device != null) {
                parts.add(new BreakdownPart(
                        "Devices, all day",
                        "Active calories from Health Connect. A floor, never added on top: it already holds the same steps and workouts",
                        r(device),
                        KCAL,
                        0,
                        deviceCounts));
            }
        } else if (device != null || !watchWorkouts.isEmpty()) {
            parts.add(new BreakdownPart(
                    "Watch and phone",
                    "Active calories from Health Connect, all day",
                    r(device),
                    KCAL,
                    0,
                    deviceCounts));
            for (ActivityItem item : watchWorkouts) {
                parts.add(new BreakdownPart(
                        item.description(),
                        minutes(item.durationMin()) + "already in the watch's day total",
                        null,
                        KCAL,
                        1,
                        deviceCounts));
            }
        }

        return new Active(parts, activeSummary(input, source, total));
    }

    /**
     * "9,000 steps, less 1,200 during sessions · 5.2 km × 0.5 kcal per km per kg × 90 kg · 12 floors
     * climbed, 29 kcal".
     */
    static String stepsDetail(StepsBurn b, EngineParams p) {
        if (b == null || b.kcal() == null) {
            return "Your steps worked as calories";
        }
        List<String> parts = new ArrayList<>();
        parts.add(Fmt.number(b.steps(), 0) + " steps"
                + (b.sessionSteps() > 0
                        ? ", less " + Fmt.number(b.sessionSteps(), 0) + " during workouts, which count there"
                        : ""));
        if (b.km() != null) {
            parts.add(Fmt.number(b.km(), 1) + " km × " + plain(p.kcalPerKmPerKg()) + " kcal per km per kg × "
                    + Fmt.number(b.kg(), 1) + " kg");
        } else {
            parts.add(Fmt.number(b.counted(), 0) + " × " + plain(p.kcalPerStepPerKg()) + " kcal per step per kg × "
                    + Fmt.number(b.kg(), 1) + " kg");
        }
        if (b.floors() != null) {
            parts.add(Fmt.number(b.floors(), 0) + " floors climbed, " + Fmt.kcal(b.floorsKcal()) + " kcal");
        }
        return String.join(" · ", parts);
    }

    /** 0.5, 0.00038: a rate as set, without trailing zeros. */
    private static String plain(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** A gym session: its entry came from a finished session, or the session carries burn figures. */
    private static boolean gym(ActivityItem item) {
        return "WORKOUT".equals(item.source()) || item.watchKcal() != null || item.coachKcal() != null;
    }

    static String sessionDetail(ActivityItem item) {
        Double watch = item.watchKcal();
        Double coach = item.coachKcal();
        Double total = item.coachTotalKcal();
        String coachText = coach == null
                ? null
                : total != null && total > coach
                        ? "Coach: " + Fmt.kcal(total) + " in total, " + Fmt.kcal(coach) + " active ("
                                + Fmt.kcal(total - coach) + " is resting burn, already counted)"
                        : "Coach: " + Fmt.kcal(coach) + " from your sets";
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
        if (source == ActiveKcalSource.ADDED) {
            List<String> named = new ArrayList<>();
            if (steps != null) {
                named.add("steps " + Fmt.kcal(steps));
            }
            if (logged != null) {
                named.add("gym and logged activity " + Fmt.kcal(logged));
            }
            if (input.deviceWorkoutsKcal() != null) {
                named.add("device workouts " + Fmt.kcal(input.deviceWorkoutsKcal()));
            }
            Double added = input.addedKcal();
            String sum = named.isEmpty() ? "" : String.join(" + ", named) + " = " + Fmt.kcal(added) + " kcal. ";
            if (device != null && (added == null || device > added)) {
                return sum + "Your devices' all-day figure, " + Fmt.kcal(device)
                        + " kcal, is higher, so it counts: they saw movement nothing else here records.";
            }
            if (device != null) {
                return sum + "Your devices' all-day figure, " + Fmt.kcal(device)
                        + " kcal, is lower, so the added figure counts.";
            }
            return sum.strip();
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
