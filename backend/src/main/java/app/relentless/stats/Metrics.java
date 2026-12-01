package app.relentless.stats;

import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.engine.Reading;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.MetricInfo;
import app.relentless.stats.source.MetricProvider;
import app.relentless.stats.source.NutritionTotals;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Every metric the stats service knows (SPEC §5.5), and how to read its daily values from a {@link
 * Snapshot}. Metrics owned by other features (heart rate, sleep, training) come from {@link
 * MetricProvider}s; until one is registered they're reported as unavailable.
 */
@Component
public class Metrics {

    private static final Pattern MEASUREMENT = Pattern.compile("measurement\\.([a-z][a-zA-Z0-9_]{0,39})(\\.trend)?");
    private static final List<String> PROVIDED_PREFIXES = List.of("heart.", "sleep.", "training.");

    private static final Map<String, Nutrient> NUTRIENTS = new LinkedHashMap<>();

    static {
        NUTRIENTS.put("intake.kcal", new Nutrient("Energy in", "kcal", NutritionTotals::kcal));
        NUTRIENTS.put("intake.protein", new Nutrient("Protein", "g", NutritionTotals::proteinG));
        NUTRIENTS.put("intake.carbs", new Nutrient("Carbs", "g", NutritionTotals::carbsG));
        NUTRIENTS.put("intake.fat", new Nutrient("Fat", "g", NutritionTotals::fatG));
        NUTRIENTS.put("intake.sugar", new Nutrient("Sugar", "g", NutritionTotals::sugarG));
        NUTRIENTS.put("intake.fibre", new Nutrient("Fibre", "g", NutritionTotals::fibreG));
        NUTRIENTS.put("alcohol.stdDrinks", new Nutrient("Alcohol", "std drinks", NutritionTotals::alcoholStd));
    }

    /** The metrics with fixed names, for listings and validation. */
    public static final List<String> NAMED = List.of(
            "intake.kcal",
            "intake.protein",
            "intake.carbs",
            "intake.fat",
            "intake.sugar",
            "intake.fibre",
            "alcohol.stdDrinks",
            "alcohol.days",
            "activity.activeKcal",
            "energy.steps",
            "energy.workouts",
            "energy.other",
            "activity.steps",
            "workouts.count",
            "gym.days",
            "weight.trend",
            "bmr.estimate",
            "bmr.raw",
            "energy.out",
            "energy.balance",
            "energy.balanceSmoothed");

    private final List<MetricProvider> providers;
    private final EnergyModel model;

    Metrics(List<MetricProvider> providers, EnergyModel model) {
        this.providers = providers;
        this.model = model;
    }

    /** Whether a metric name is one the service understands, available yet or not. */
    public static boolean isKnown(String metric) {
        return NAMED.contains(metric)
                || MEASUREMENT.matcher(metric).matches()
                || PROVIDED_PREFIXES.stream().anyMatch(metric::startsWith);
    }

    /** Whether the metric is a trend line rather than raw daily values. */
    public static boolean isTrend(String metric) {
        return metric.equals("weight.trend") || (metric.startsWith("measurement.") && metric.endsWith(".trend"));
    }

    /** The measurement type key behind a measurement or trend metric, if it is one. */
    public static Optional<String> measurementKey(String metric) {
        if (metric.equals("weight.trend")) {
            return Optional.of(SnapshotLoader.WEIGHT);
        }
        Matcher matcher = MEASUREMENT.matcher(metric);
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    /** The metric's daily values from {@code from} to {@code to}. */
    public MetricSeries series(String metric, Snapshot snapshot, LocalDate from, LocalDate to) {
        if (!isKnown(metric)) {
            throw new InvalidWindowException("Unknown metric " + metric);
        }
        EngineParams params = snapshot.params();
        Nutrient nutrient = NUTRIENTS.get(metric);
        if (nutrient != null) {
            return intake(
                    metric,
                    nutrient.label(),
                    nutrient.unit(),
                    snapshot,
                    from,
                    to,
                    n -> nutrient.read().apply(n));
        }
        return switch (metric) {
            case "alcohol.days" ->
                intake(
                        metric,
                        "Drinking days",
                        "days",
                        snapshot,
                        from,
                        to,
                        n -> n.alcoholStd() != null && n.alcoholStd() > 0 ? 1.0 : 0.0);
            case "activity.activeKcal" ->
                fromRecords(
                        metric,
                        "Active burn",
                        "kcal",
                        true,
                        snapshot,
                        from,
                        to,
                        (r, input) -> input == null ? null : input.activeKcal(params));
            // Active burn's categories (§5.4): with the resting burn, the four a day's burn is shared
            // out between. Only under activity.activeKcalSource = added.
            case "energy.steps" -> category(metric, "Steps burn", snapshot, from, to, EnergyParts.Categories::steps);
            case "energy.workouts" ->
                category(metric, "Workouts burn", snapshot, from, to, EnergyParts.Categories::workouts);
            case "energy.other" ->
                category(metric, "Other activities burn", snapshot, from, to, EnergyParts.Categories::other);
            case "activity.steps" ->
                fromRecords(metric, "Steps", "steps", true, snapshot, from, to, (r, input) -> r.steps());
            case "workouts.count" ->
                fromRecords(
                        metric,
                        "Workouts",
                        "workouts",
                        true,
                        snapshot,
                        from,
                        to,
                        (r, input) -> r.workouts() > 0
                                        || (input != null && input.status().isComplete())
                                ? (double) r.workouts()
                                : null);
            // Gym attendance (FR-TRN-29): 1 on a day with a gym session, however many, so a session
            // logged in Train and the watch's workout for it count once. A day with a session is
            // settled even while it's open, since it can't count more than once, so today's session
            // shows on the attendance chart straight away rather than after the day closes.
            case "gym.days" ->
                fromRecords(
                        metric,
                        "Gym days",
                        "days",
                        true,
                        snapshot,
                        from,
                        to,
                        (r, input) -> {
                            if (r.gymSessions() > 0) {
                                return 1.0;
                            }
                            return input != null && input.status().isComplete() ? Double.valueOf(0) : null;
                        },
                        (r, value) -> value > 0);
            case "bmr.estimate" ->
                engine(
                        metric,
                        "Resting burn",
                        "kcal",
                        false,
                        snapshot,
                        from,
                        to,
                        d -> d.bmr().estimate());
            case "bmr.raw" ->
                engine(
                        metric,
                        "Resting burn (raw)",
                        "kcal",
                        false,
                        snapshot,
                        from,
                        to,
                        d -> d.bmr().raw());
            case "energy.out" -> engine(metric, "Energy out", "kcal", true, snapshot, from, to, DayResult::out);
            case "energy.balance" ->
                engine(metric, "Energy balance", "kcal", true, snapshot, from, to, DayResult::balance);
            case "energy.balanceSmoothed" ->
                engine(metric, "Smoothed deficit", "kcal", false, snapshot, from, to, DayResult::balanceSmoothed);
            default -> {
                Optional<String> key = measurementKey(metric);
                if (key.isPresent()) {
                    yield isTrend(metric)
                            ? trend(metric, key.get(), snapshot, from, to)
                            : measurement(metric, key.get(), snapshot, from, to);
                }
                yield provided(metric, snapshot, from, to);
            }
        };
    }

    /** Food and drink: a value on every complete day (0 if nothing logged) and on open days with food. */
    private MetricSeries intake(
            String metric,
            String label,
            String unit,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            Function<NutritionTotals, Double> read) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (DayInput input : snapshot.inputs().subMap(from, true, to, true).values()) {
            DayRecord record = snapshot.records().get(input.date());
            Double value = record.nutrition() == null ? null : read.apply(record.nutrition());
            boolean complete = input.status().isComplete();
            if (value == null && complete) {
                value = 0.0;
            }
            if (value == null) {
                continue;
            }
            values.add(new DailyValue(
                    input.date(), value, input.dayMix(), input.status() == DayStatus.RECONSTRUCTED, !complete));
            if (complete) {
                weights.put(input.date(), input.weight(snapshot.params()));
            }
        }
        return new MetricSeries(metric, label, unit, true, true, values, weights);
    }

    private interface RecordReader {
        Double read(DayRecord record, DayInput input);
    }

    private MetricSeries fromRecords(
            String metric,
            String label,
            String unit,
            boolean additive,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            RecordReader reader) {
        return fromRecords(metric, label, unit, additive, snapshot, from, to, reader, (r, value) -> false);
    }

    /**
     * As above, with {@code settled} saying when an open day's value is already final, so it counts
     * as complete rather than partial.
     */
    private MetricSeries fromRecords(
            String metric,
            String label,
            String unit,
            boolean additive,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            RecordReader reader,
            BiPredicate<DayRecord, Double> settled) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (DayRecord record : snapshot.records().subMap(from, true, to, true).values()) {
            DayInput input = snapshot.inputs().get(record.date());
            Double value = reader.read(record, input);
            if (value == null) {
                continue;
            }
            DayStatus status = input == null ? DayStatus.OPEN : input.status();
            ProvenanceMix mix =
                    record.activityMix().isEmpty() ? ProvenanceMix.of(Provenance.PRECISE, 1) : record.activityMix();
            boolean partial = status == DayStatus.OPEN && !settled.test(record, value);
            values.add(new DailyValue(record.date(), value, mix, status == DayStatus.RECONSTRUCTED, partial));
            if (!partial) {
                weights.put(record.date(), mix.weight(snapshot.params()));
            }
        }
        return new MetricSeries(metric, label, unit, additive, true, values, weights);
    }

    /** One of active burn's categories, day by day, from the same figures as the day's breakdown. */
    private MetricSeries category(
            String metric,
            String label,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            java.util.function.ToDoubleFunction<EnergyParts.Categories> part) {
        return fromRecords(metric, label, "kcal", true, snapshot, from, to, (r, input) -> {
            EnergyParts.Categories c = snapshot.categories(r.date());
            return c == null ? null : part.applyAsDouble(c);
        });
    }

    /** Engine results: coverage follows the intake data the model rests on. */
    private MetricSeries engine(
            String metric,
            String label,
            String unit,
            boolean additive,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            Function<DayResult, Double> read) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (DayResult day : snapshot.timeline().between(from, to).values()) {
            DayInput input = snapshot.inputs().get(day.date());
            if (input != null && input.status().isComplete()) {
                weights.put(day.date(), input.weight(snapshot.params()));
            }
            Double value = read.apply(day);
            if (value == null) {
                continue;
            }
            ProvenanceMix mix =
                    metric.startsWith("bmr.") ? day.bmr().mix() : (input == null ? ProvenanceMix.NONE : input.dayMix());
            boolean partial = !metric.startsWith("bmr.") && !metric.equals("energy.balanceSmoothed") && day.partial();
            values.add(new DailyValue(day.date(), value, mix, day.status() == DayStatus.RECONSTRUCTED, partial));
        }
        return new MetricSeries(metric, label, unit, additive, true, values, weights);
    }

    private MetricSeries measurement(String metric, String key, Snapshot snapshot, LocalDate from, LocalDate to) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (Reading reading : Reading.firstPerDay(snapshot.readings(key))) {
            if (reading.date().isBefore(from) || reading.date().isAfter(to)) {
                continue;
            }
            values.add(new DailyValue(
                    reading.date(), reading.value(), ProvenanceMix.of(reading.provenance(), 1), false, false));
            weights.put(reading.date(), reading.provenance().weight(snapshot.params()));
        }
        return new MetricSeries(metric, label(key), unit(key, snapshot), false, true, values, weights);
    }

    private MetricSeries trend(String metric, String key, Snapshot snapshot, LocalDate from, LocalDate to) {
        List<Reading> readings = Reading.firstPerDay(snapshot.readings(key));
        // Weight's trend is already on the timeline; other types use the same trend settings (§5.2).
        NavigableMap<LocalDate, Double> trend = key.equals(SnapshotLoader.WEIGHT)
                ? weightTrend(snapshot)
                : model.trend(readings, snapshot.today(), snapshot.params());
        List<DailyValue> values = new ArrayList<>();
        for (Map.Entry<LocalDate, Double> entry :
                trend.subMap(from, true, to, true).entrySet()) {
            values.add(new DailyValue(
                    entry.getKey(), entry.getValue(), ProvenanceMix.of(Provenance.PRECISE, 1), false, false));
        }
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (Reading reading : readings) {
            if (!reading.date().isBefore(from) && !reading.date().isAfter(to)) {
                weights.put(reading.date(), reading.provenance().weight(snapshot.params()));
            }
        }
        return new MetricSeries(metric, label(key) + " trend", unit(key, snapshot), false, true, values, weights);
    }

    private static NavigableMap<LocalDate, Double> weightTrend(Snapshot snapshot) {
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        for (DayResult day : snapshot.timeline().days().values()) {
            if (day.trendWeight() != null) {
                trend.put(day.date(), day.trendWeight());
            }
        }
        return trend;
    }

    private MetricSeries provided(String metric, Snapshot snapshot, LocalDate from, LocalDate to) {
        for (MetricProvider provider : providers) {
            if (provider.supports(metric)) {
                MetricInfo info = provider.info(metric);
                List<DailyValue> values = provider.daily(snapshot.userId(), metric, from, to);
                Map<LocalDate, Double> weights = new LinkedHashMap<>();
                for (DailyValue value : values) {
                    if (!value.partial()) {
                        weights.put(
                                value.date(),
                                value.mix().isEmpty() ? 1.0 : value.mix().weight(snapshot.params()));
                    }
                }
                return new MetricSeries(metric, info.label(), info.unit(), info.additive(), true, values, weights);
            }
        }
        return new MetricSeries(metric, metric, null, false, false, List.of(), Map.of());
    }

    private static String label(String key) {
        String spaced = key.replace('_', ' ');
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private static String unit(String key, Snapshot snapshot) {
        return snapshot.entries().measurementUnit(snapshot.userId(), key).orElse(null);
    }

    private record Nutrient(String label, String unit, Function<NutritionTotals, Double> read) {}
}
