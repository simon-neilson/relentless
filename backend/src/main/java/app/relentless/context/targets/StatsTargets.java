package app.relentless.context.targets;

import app.relentless.stats.source.DerivedTargets;
import app.relentless.stats.source.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Confirmed derived targets (FR-CTX-06) as the stats service draws them: Today's ticks and the
 * charts' target lines (FR-TRD-01, FR-TRD-02).
 *
 * <p>A target's metric is the key Claude or the person chose ({@code protein_g}); the stats service
 * names metrics its own way ({@code intake.protein}). The keys the target prompt suggests are mapped
 * here, a key that's already a stats metric is kept, and {@code <measurement>_<unit>} becomes that
 * measurement. A target the person adds gets its key from the name they typed, so plain names are
 * read too: "Protein" ({@code protein}), "Daily protein" and "Protein target" all mean {@code
 * intake.protein}. A target with no stats metric, such as water, isn't drawn.
 *
 * <p>A target deficit ({@code deficit_kcal}, or any key that names a deficit, such as {@code
 * daily_deficit} from a target typed in by hand) is written as a positive number of kcal, as people
 * say it. The stats service's {@code energy.balance} is negative for a deficit, so the deficit
 * becomes that metric with its sign and direction flipped: "a deficit of at least 500 kcal" is a
 * balance of at most −500. Today's calories-left budget reads it from there (FR-TRD-07).
 *
 * <p>Weekly targets are left out: the stats service draws daily figures, and a weekly figure on a
 * daily line would mislead.
 */
@Component
public class StatsTargets implements DerivedTargets {

    /** The daily energy balance, negative for a deficit. */
    static final String BALANCE = "energy.balance";

    /** The keys {@code context/prompts/targets.md} suggests, and the stats metric each one is. */
    static final Map<String, String> METRICS = Map.ofEntries(
            Map.entry("weight_kg", "weight.trend"),
            Map.entry("waist_cm", "measurement.waist"),
            Map.entry("body_fat_pct", "measurement.body_fat_pct"),
            Map.entry("energy_kcal", "intake.kcal"),
            Map.entry("deficit_kcal", BALANCE),
            Map.entry("protein_g", "intake.protein"),
            Map.entry("carbs_g", "intake.carbs"),
            Map.entry("fat_g", "intake.fat"),
            Map.entry("fibre_g", "intake.fibre"),
            Map.entry("fiber_g", "intake.fibre"),
            Map.entry("sugar_g", "intake.sugar"),
            Map.entry("alcohol_std_drinks", "alcohol.stdDrinks"),
            Map.entry("steps", "activity.steps"),
            Map.entry("active_kcal", "activity.activeKcal"),
            Map.entry("training_sessions", "workouts.count"),
            Map.entry("gym_days", "gym.days"),
            Map.entry("sleep_hours", "sleep.duration"),
            Map.entry("resting_hr_bpm", "heart.resting"),
            Map.entry("meals", "meals.count"),
            Map.entry("breakfast_days", "meals.breakfast"),
            Map.entry("lunch_days", "meals.lunch"),
            Map.entry("dinner_days", "meals.dinner"),
            Map.entry("active_minutes", "activity.activeMinutes"),
            Map.entry("active_hours", "activity.activeHours"),
            Map.entry("longest_still_hours", "activity.longestStillHours"),
            Map.entry("runs", "runs.count"),
            Map.entry("run_km", "runs.distanceKm"),
            Map.entry("run_minutes", "runs.minutes"),
            Map.entry("longest_run_km", "runs.longestKm"),
            Map.entry("run_pace_min_per_km", "runs.paceMinPerKm"),
            Map.entry("sport_minutes", "sport.minutes"));

    /**
     * Plain names for a metric, as a key made from a typed name reads once {@link #FILLER} words are
     * dropped: "Daily protein" → {@code daily_protein} → {@code protein}.
     */
    static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("protein", "intake.protein"),
            Map.entry("carbs", "intake.carbs"),
            Map.entry("carb", "intake.carbs"),
            Map.entry("carbohydrate", "intake.carbs"),
            Map.entry("carbohydrates", "intake.carbs"),
            Map.entry("fat", "intake.fat"),
            Map.entry("fats", "intake.fat"),
            Map.entry("fibre", "intake.fibre"),
            Map.entry("fiber", "intake.fibre"),
            Map.entry("sugar", "intake.sugar"),
            Map.entry("sugars", "intake.sugar"),
            Map.entry("kcal", "intake.kcal"),
            Map.entry("calories", "intake.kcal"),
            Map.entry("calorie", "intake.kcal"),
            Map.entry("energy", "intake.kcal"),
            Map.entry("steps", "activity.steps"),
            Map.entry("step", "activity.steps"),
            Map.entry("active_calories", "activity.activeKcal"),
            Map.entry("active_energy", "activity.activeKcal"),
            Map.entry("active_burn", "activity.activeKcal"),
            Map.entry("alcohol", "alcohol.stdDrinks"),
            Map.entry("standard_drinks", "alcohol.stdDrinks"),
            Map.entry("drinks", "alcohol.stdDrinks"),
            Map.entry("sleep", "sleep.duration"),
            Map.entry("weight", "weight.trend"),
            Map.entry("body_weight", "weight.trend"),
            Map.entry("bodyweight", "weight.trend"),
            Map.entry("waist", "measurement.waist"),
            Map.entry("resting_heart_rate", "heart.resting"),
            Map.entry("resting_hr", "heart.resting"),
            Map.entry("training_sessions", "workouts.count"),
            Map.entry("workouts", "workouts.count"),
            Map.entry("gym_days", "gym.days"),
            Map.entry("training_days", "gym.days"),
            Map.entry("meals", "meals.count"),
            Map.entry("meal", "meals.count"),
            Map.entry("regular_meals", "meals.count"),
            Map.entry("main_meals", "meals.count"),
            Map.entry("breakfast", "meals.breakfast"),
            Map.entry("breakfasts", "meals.breakfast"),
            Map.entry("lunch", "meals.lunch"),
            Map.entry("lunches", "meals.lunch"),
            Map.entry("dinner", "meals.dinner"),
            Map.entry("dinners", "meals.dinner"),
            Map.entry("active_minutes", "activity.activeMinutes"),
            Map.entry("activity_minutes", "activity.activeMinutes"),
            Map.entry("exercise_minutes", "activity.activeMinutes"),
            Map.entry("active_hours", "activity.activeHours"),
            Map.entry("runs", "runs.count"),
            Map.entry("run", "runs.count"),
            Map.entry("running", "runs.count"),
            Map.entry("run_distance", "runs.distanceKm"),
            Map.entry("running_distance", "runs.distanceKm"),
            Map.entry("longest_run", "runs.longestKm"),
            Map.entry("run_pace", "runs.paceMinPerKm"),
            Map.entry("running_pace", "runs.paceMinPerKm"),
            Map.entry("sport", "sport.minutes"),
            Map.entry("sport_minutes", "sport.minutes"));

    /** Words around a metric's name that don't change what it measures: "daily", "target", "g". */
    private static final Set<String> FILLER = Set.of(
            "daily", "day", "weekly", "week", "a", "per", "each", "every", "my", "target", "goal", "total", "intake",
            "eat", "eaten", "min", "minimum", "max", "maximum", "at", "least", "most", "of", "g", "grams", "gram", "kg",
            "kgs", "hours", "hrs", "h", "bpm", "count");

    /** Measurement types a {@code <key>_<unit>} metric can name. */
    private static final List<String> UNITS = List.of("_cm", "_mm", "_kg", "_pct", "_bpm", "_mmhg");

    private final TargetService targets;

    StatsTargets(TargetService targets) {
        this.targets = targets;
    }

    @Override
    public List<Target> activeOn(UUID userId, LocalDate date) {
        List<Target> drawn = new ArrayList<>();
        for (TargetsApi.Target t : targets.confirmed(userId, date)) {
            if (t.cadence() == TargetCadence.WEEKLY) {
                continue;
            }
            if (t.value() == null) {
                continue;
            }
            if (isDeficit(t.metric())) {
                drawn.addAll(deficit(t));
                continue;
            }
            Optional<String> metric = statsMetric(t.metric());
            if (metric.isEmpty()) {
                continue;
            }
            switch (t.comparator()) {
                case AT_LEAST ->
                    drawn.add(target(t, metric.get(), "atLeast", t.value().doubleValue()));
                case AT_MOST ->
                    drawn.add(target(t, metric.get(), "atMost", t.value().doubleValue()));
                case EQUAL ->
                    drawn.add(target(t, metric.get(), "about", t.value().doubleValue()));
                case BETWEEN -> {
                    drawn.add(target(t, metric.get(), "atLeast", t.value().doubleValue()));
                    if (t.valueHigh() != null) {
                        drawn.add(
                                target(t, metric.get(), "atMost", t.valueHigh().doubleValue()));
                    }
                }
            }
        }
        return drawn;
    }

    /** Whether a target's key names a calorie deficit, such as {@code deficit_kcal}. */
    public static boolean isDeficit(String key) {
        return key != null && !key.contains(".") && key.toLowerCase(Locale.ROOT).contains("deficit");
    }

    /**
     * A deficit target as {@code energy.balance} targets: the deficit's sign and direction flipped,
     * whatever sign it was typed with.
     */
    static List<Target> deficit(TargetsApi.Target t) {
        double low = Math.abs(t.value().doubleValue());
        return switch (t.comparator()) {
            case AT_LEAST -> List.of(target(t, BALANCE, "atMost", -low));
            case AT_MOST -> List.of(target(t, BALANCE, "atLeast", -low));
            case EQUAL -> List.of(target(t, BALANCE, "about", -low));
            case BETWEEN -> {
                List<Target> both = new ArrayList<>();
                both.add(target(t, BALANCE, "atMost", -low));
                if (t.valueHigh() != null) {
                    both.add(target(
                            t, BALANCE, "atLeast", -Math.abs(t.valueHigh().doubleValue())));
                }
                yield both;
            }
        };
    }

    /** The stats metric a target's key names, if it has one. */
    public static Optional<String> statsMetric(String key) {
        if (key == null || TargetService.isHabit(key)) {
            return Optional.empty();
        }
        if (isDeficit(key)) {
            return Optional.of(BALANCE);
        }
        String k = key.toLowerCase(Locale.ROOT);
        String mapped = METRICS.get(k);
        if (mapped != null) {
            return Optional.of(mapped);
        }
        if (k.contains(".")) {
            // Already a stats metric, such as intake.protein.
            return Optional.of(key);
        }
        String plain = Arrays.stream(k.split("_"))
                .filter(word -> !word.isEmpty() && !FILLER.contains(word))
                .collect(Collectors.joining("_"));
        String named = NAMES.get(plain);
        if (named != null) {
            return Optional.of(named);
        }
        for (String unit : UNITS) {
            if (k.endsWith(unit) && k.length() > unit.length()) {
                return Optional.of("measurement." + k.substring(0, k.length() - unit.length()));
            }
        }
        return Optional.empty();
    }

    private static Target target(TargetsApi.Target t, String metric, String comparator, double value) {
        return new Target(t.name(), metric, comparator, value, t.unit());
    }
}
