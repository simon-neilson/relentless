package app.relentless.stats;

import app.relentless.common.db.TransactionMemo;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.engine.Reading;
import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionCatalog.Report;
import app.relentless.sessions.SessionCatalog.Total;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistry.SessionMetric;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.HourlySteps;
import app.relentless.stats.source.MetricInfo;
import app.relentless.stats.source.MetricProvider;
import app.relentless.stats.source.NutritionTotals;
import app.relentless.stats.source.NutritionTotals.Meals;
import app.relentless.stats.source.RecordedTotal;
import app.relentless.stats.source.Sessions;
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
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Every metric the stats service knows (SPEC §5.5), and how to read its daily values from a {@link
 * Snapshot}. Metrics owned by other features (heart rate, sleep, training) come from {@link
 * MetricProvider}s; until one is registered they're reported as unavailable.
 */
@Component
public class Metrics {

    private static final Pattern MEASUREMENT = Pattern.compile("measurement\\.([a-z][a-zA-Z0-9_]{0,39})(\\.trend)?");
    private static final List<String> PROVIDED_PREFIXES = List.of("heart.", "sleep.", "training.", "money.");
    private static final Pattern ESTIMATE = Pattern.compile("estimate\\.([a-z][a-zA-Z0-9]{0,39})");
    private static final Pattern SESSIONS = Pattern.compile("sessions(\\.[a-z][a-z0-9_]{0,39}){2,3}");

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
            "meals.count",
            "meals.breakfast",
            "meals.lunch",
            "meals.dinner",
            "activity.activeMinutes",
            "activity.activeHours",
            "activity.longestStillHours",
            "weight.trend",
            "bmr.estimate",
            "bmr.raw",
            "energy.out",
            "energy.balance",
            "energy.balanceSmoothed");

    private final List<MetricProvider> providers;
    private final EnergyModel model;
    private final EngineSettings settings;

    Metrics(List<MetricProvider> providers, EnergyModel model, EngineSettings settings) {
        this.providers = providers;
        this.model = model;
        this.settings = settings;
    }

    /**
     * Whether a metric name is one the service understands, available yet or not. A session metric
     * ({@code sessions.<category>[.<type>].<figure>}, FR-TRN-39) has the right shape here; whether
     * the person has that category or type is {@link #isKnown(String, Snapshot)}.
     */
    public static boolean isKnown(String metric) {
        return NAMED.contains(metric)
                || MEASUREMENT.matcher(metric).matches()
                || estimate(metric).isPresent()
                || SESSIONS.matcher(metric).matches()
                || SessionCatalog.starter().metricName(metric).isPresent()
                || PROVIDED_PREFIXES.stream().anyMatch(metric::startsWith);
    }

    /** Whether the metric is known, and a session metric is one of this person's. */
    public static boolean isKnown(String metric, Snapshot snapshot) {
        if (snapshot.sessions().metric(metric).isPresent()) {
            return true;
        }
        return isKnown(metric) && !isSession(metric);
    }

    /** Whether the name is a session metric's, by its shape or as an older name for one. */
    public static boolean isSession(String metric) {
        return SESSIONS.matcher(metric).matches()
                || SessionCatalog.starter().metricName(metric).isPresent();
    }

    /** Which way a metric is better, where that holds for everyone. */
    public enum Better {
        HIGHER,
        LOWER
    }

    /**
     * Which way a metric is better for everyone, such as more steps (FR-TRD-04). Most metrics have
     * none: whether less weight or more sleep is better depends on the person's goals, so both a new
     * low and a new high count there.
     */
    public static Optional<Better> better(String metric) {
        return switch (metric) {
            case "activity.steps", "activity.activeMinutes", "activity.activeHours" -> Optional.of(Better.HIGHER);
            case "activity.longestStillHours" -> Optional.of(Better.LOWER);
            default -> Optional.empty();
        };
    }

    /** Whether the metric is a trend line rather than raw daily values. */
    public static boolean isTrend(String metric) {
        return metric.equals("weight.trend") || (metric.startsWith("measurement.") && metric.endsWith(".trend"));
    }

    /**
     * Whether the metric's values stop at the last day its figures are complete for, such as
     * money's (FR-MON-09): days after its last value are unknown, never nothing.
     */
    public boolean stopsWhereComplete(String metric) {
        return providers.stream().anyMatch(p -> p.supports(metric) && p.stopsWhereComplete(metric));
    }

    /** Whether a day's value is one whole reading, final once it arrives, such as a night's sleep. */
    public boolean wholeOnArrival(String metric) {
        return providers.stream().anyMatch(p -> p.supports(metric) && p.wholeOnArrival(metric));
    }

    /** The equation behind an estimate metric ({@code estimate.<key>}, FR-MEAS-06), if it is one. */
    public static Optional<EstimateCatalog.Equation> estimate(String metric) {
        Matcher matcher = ESTIMATE.matcher(metric);
        return matcher.matches() ? EstimateCatalog.standard().find(matcher.group(1)) : Optional.empty();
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
        MetricSeries named = activity(metric, snapshot, from, to);
        if (named == null) {
            named = engineFigures(metric, snapshot, from, to);
        }
        return named != null ? named : open(metric, snapshot, from, to);
    }

    /** Drinking, active burn and its categories, steps, meals and movement; null for any other metric. */
    private @Nullable MetricSeries activity(String metric, Snapshot snapshot, LocalDate from, LocalDate to) {
        EngineParams params = snapshot.params();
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
            // Meals (FR-GOAL-12): which of breakfast, lunch and dinner have an entry. A day with no
            // food logged has no value, so a day that wasn't logged isn't a day of skipped meals.
            case "meals.count" -> meals(metric, "Meals", "meals", snapshot, from, to, Meals::count);
            case "meals.breakfast" ->
                meals(metric, "Breakfast", "days", snapshot, from, to, m -> m.breakfast() ? 1 : 0);
            case "meals.lunch" -> meals(metric, "Lunch", "days", snapshot, from, to, m -> m.lunch() ? 1 : 0);
            case "meals.dinner" -> meals(metric, "Dinner", "days", snapshot, from, to, m -> m.dinner() ? 1 : 0);
            // Movement (FR-ACT-06), from the day's sessions: a value on a day with any activity,
            // device or logged, and none on a day with no activity at all.
            case "activity.activeMinutes" ->
                sessions(metric, "Active minutes", "min", true, snapshot, from, to, Sessions::activeMinutes);
            // Movement from the steps hour by hour: no value on a day without them.
            case "activity.activeHours" ->
                hourly(metric, "Active hours", "hours", true, snapshot, from, to, (day, hours, s) ->
                        (double) MovementMeasures.activeHours(day.steps(), s.activeHourSteps(), hours.upTo()));
            case "activity.longestStillHours" ->
                hourly(metric, "Longest without moving", "h", false, snapshot, from, to, (day, hours, s) -> {
                    int wake = day.wakeHour() != null ? day.wakeHour() : s.wakingFromHour();
                    int bed = day.bedHour() != null ? day.bedHour() : s.wakingToHour();
                    Integer still = MovementMeasures.longestStill(
                            day.steps(), s.activeHourSteps(), wake, Math.min(bed, hours.completed()));
                    return still == null ? null : still.doubleValue();
                });
            default -> null;
        };
    }

    /** The energy model's own figures for each day; null for any other metric. */
    private @Nullable MetricSeries engineFigures(String metric, Snapshot snapshot, LocalDate from, LocalDate to) {
        return switch (metric) {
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
            default -> null;
        };
    }

    /**
     * The metrics held as data rather than named here: session categories and types, estimates,
     * measurements and their trends, and anything a connected source provides.
     */
    private MetricSeries open(String metric, Snapshot snapshot, LocalDate from, LocalDate to) {
        Optional<SessionMetric> session = snapshot.sessions().metric(metric);
        if (session.isPresent()) {
            return session(session.get(), snapshot, from, to);
        }
        if (isSession(metric)) {
            // Not one of this person's categories or types, or one they no longer have.
            return new MetricSeries(metric, metric, null, true, false, List.of(), Map.of());
        }
        Optional<EstimateCatalog.Equation> equation = estimate(metric);
        if (equation.isPresent()) {
            return estimate(metric, equation.get(), snapshot, from, to);
        }
        Optional<String> key = measurementKey(metric);
        if (key.isPresent()) {
            return isTrend(metric)
                    ? trend(metric, key.get(), snapshot, from, to)
                    : measurement(metric, key.get(), snapshot, from, to);
        }
        return provided(metric, snapshot, from, to);
    }

    /**
     * Food and drink: a value on every day with food logged, open days included, and 0 on a day the
     * person closed by hand with nothing logged (a fasting day). A day with no food that closed on
     * its own at the cut-off has no value: it was never logged, so it's never read as 0 (SPEC §5.5).
     */
    private MetricSeries intake(
            String metric,
            String label,
            String unit,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            Function<NutritionTotals, Double> read) {
        return intake(metric, label, unit, snapshot, from, to, read, true);
    }

    /**
     * As above; with {@code zeroWhenNone} false, a fasting day has no value rather than 0.
     */
    private MetricSeries intake(
            String metric,
            String label,
            String unit,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            Function<NutritionTotals, Double> read,
            boolean zeroWhenNone) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (DayInput input : snapshot.inputs().subMap(from, true, to, true).values()) {
            DayRecord record = snapshot.records().get(input.date());
            Double value = record.nutrition() == null ? null : read.apply(record.nutrition());
            boolean complete = input.status().isComplete();
            if (value == null && input.intakeComplete() && zeroWhenNone) {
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

    /** Which of a day's main meals were logged, day by day; no value on a day with no food logged. */
    private MetricSeries meals(
            String metric,
            String label,
            String unit,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            java.util.function.ToIntFunction<Meals> read) {
        return intake(metric, label, unit, snapshot, from, to, n -> (double) read.applyAsInt(n.meals()), false);
    }

    /**
     * A session metric (FR-TRN-39): a category's or a type's count, minutes or days, or a type's
     * named total, from the day's sessions. A count, minutes, days or summed total is 0 on a complete
     * day with none; the best, the latest and a rate have a value only on a day with one.
     */
    private MetricSeries session(SessionMetric m, Snapshot snapshot, LocalDate from, LocalDate to) {
        SessionRegistry registry = snapshot.sessions();
        List<String> typeKeys = m.type() != null
                ? List.of(m.type().key())
                : registry.typesIn(m.category()).stream()
                        .map(SessionRegistry.Type::key)
                        .toList();
        Function<DayRecord, Sessions.Tally> tally = r -> {
            Sessions sessions = r.movement().sessions();
            Sessions.Tally t = Sessions.Tally.NONE;
            if (sessions != null) {
                for (String key : typeKeys) {
                    t = t.plus(sessions.of(key));
                }
            }
            return t;
        };
        if (m.measure() != null) {
            boolean days = m.measure().equals(SessionRegistry.DAYS);
            return fromRecords(
                    m.name(),
                    m.label(),
                    m.unit(),
                    true,
                    snapshot,
                    from,
                    to,
                    (r, input) -> {
                        Sessions.Tally t = tally.apply(r);
                        if (t.count() > 0) {
                            return switch (m.measure()) {
                                case SessionRegistry.COUNT -> (double) t.count();
                                case SessionRegistry.MINUTES -> t.minutes();
                                default -> 1.0;
                            };
                        }
                        return input != null && input.status().isComplete() ? Double.valueOf(0) : null;
                    },
                    // A day with a session counts once however many, so it's settled while open.
                    (r, value) -> days && value > 0);
        }
        Total total = m.total();
        if (total.from() == SessionCatalog.Source.RECORDED) {
            return recorded(m, snapshot, from, to);
        }
        return fromRecords(m.name(), m.label(), m.unit(), m.additive(), snapshot, from, to, (r, input) -> {
            Sessions.Tally t = tally.apply(r);
            if (t.count() == 0) {
                return total.report() == Report.SUM
                                && input != null
                                && input.status().isComplete()
                        ? Double.valueOf(0)
                        : null;
            }
            boolean distance = total.from() == SessionCatalog.Source.DISTANCE;
            return switch (total.report()) {
                case SUM -> distance ? t.km() : t.minutes();
                case LATEST -> distance ? t.lastKm() : t.lastMinutes();
                case BEST ->
                    total.better() == SessionCatalog.Better.LESS
                            ? (distance ? t.shortestKm() : t.shortestMinutes())
                            : (distance ? t.longestKm() : t.longestMinutes());
                case RATE -> rate(t, total);
            };
        });
    }

    /**
     * A total a source records (FR-SRC-04), from what it read on each day. A day it read nothing has
     * no value, even a summed total: nothing is assumed, not even a nought. A day's readings, when
     * there are several, are summed, or the last or the best taken, as the total says. A reading is
     * as it was read, so it counts as complete even today.
     */
    private MetricSeries recorded(SessionMetric m, Snapshot snapshot, LocalDate from, LocalDate to) {
        Total total = m.total();
        Map<LocalDate, List<RecordedTotal>> byDay = new TreeMap<>();
        for (RecordedTotal t : snapshot.entries().recordedTotals(snapshot.userId(), from, to)) {
            if (t.typeKey().equals(m.type().key()) && t.total().equals(total.key())) {
                byDay.computeIfAbsent(t.date(), d -> new ArrayList<>()).add(t);
            }
        }
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        for (Map.Entry<LocalDate, List<RecordedTotal>> day : byDay.entrySet()) {
            List<RecordedTotal> read = day.getValue();
            double value = switch (total.report()) {
                case SUM -> read.stream().mapToDouble(RecordedTotal::value).sum();
                case BEST ->
                    total.better() == SessionCatalog.Better.LESS
                            ? read.stream()
                                    .mapToDouble(RecordedTotal::value)
                                    .min()
                                    .orElseThrow()
                            : read.stream()
                                    .mapToDouble(RecordedTotal::value)
                                    .max()
                                    .orElseThrow();
                case LATEST, RATE -> read.getLast().value();
            };
            ProvenanceMix mix = ProvenanceMix.NONE;
            for (RecordedTotal t : read) {
                mix = mix.plus(ProvenanceMix.of(t.provenance(), 1));
            }
            mix = mix.shares();
            values.add(new DailyValue(day.getKey(), value, mix, false, false));
            weights.put(day.getKey(), mix.weight(snapshot.params()));
        }
        return new MetricSeries(m.name(), m.label(), m.unit(), m.additive(), true, values, weights);
    }

    /** A rate over the sessions with both figures: one summed over the other summed. */
    private static Double rate(Sessions.Tally t, Total total) {
        if (t.pairedKm() <= 0 || t.pairedMinutes() <= 0 || total.from() == total.per()) {
            return null;
        }
        return total.from() == SessionCatalog.Source.MINUTES
                ? t.pairedMinutes() / t.pairedKm()
                : t.pairedKm() / t.pairedMinutes();
    }

    /** One of the day's session figures, on a day with any activity. */
    private MetricSeries sessions(
            String metric,
            String label,
            String unit,
            boolean additive,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            Function<Sessions, Double> read) {
        return fromRecords(metric, label, unit, additive, snapshot, from, to, (r, input) -> {
            Sessions sessions = r.movement().sessions();
            return sessions == null ? null : read.apply(sessions);
        });
    }

    /** How much of a day has gone: every hour of a past day, and those up to now of today. */
    private record Hours(int completed, int upTo) {}

    private interface HourReader {
        Double read(HourlySteps day, Hours hours, EngineSettings.MovementSettings settings);
    }

    /** A figure from the day's steps hour by hour (FR-ACT-06); today's counts the hours so far. */
    private MetricSeries hourly(
            String metric,
            String label,
            String unit,
            boolean additive,
            Snapshot snapshot,
            LocalDate from,
            LocalDate to,
            HourReader reader) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        LocalDate last = to.isAfter(snapshot.today()) ? snapshot.today() : to;
        if (!last.isBefore(from)) {
            EngineSettings.MovementSettings movement = settings.movement(snapshot.userId());
            java.time.LocalDateTime now = snapshot.now().atZone(snapshot.zone()).toLocalDateTime();
            for (HourlySteps day : snapshot.entries().hourlySteps(snapshot.userId(), from, last, snapshot.zone())) {
                Hours hours;
                if (now.toLocalDate().isAfter(day.date())) {
                    hours = new Hours(24, 24);
                } else if (now.toLocalDate().equals(day.date())) {
                    hours = new Hours(now.getHour(), now.getHour() + 1);
                } else {
                    continue;
                }
                Double value = reader.read(day, hours, movement);
                if (value == null) {
                    continue;
                }
                boolean partial = snapshot.status(day.date()) == DayStatus.OPEN;
                values.add(new DailyValue(day.date(), value, ProvenanceMix.of(Provenance.PRECISE, 1), false, partial));
                if (!partial) {
                    weights.put(day.date(), Provenance.PRECISE.weight(snapshot.params()));
                }
            }
        }
        return new MetricSeries(metric, label, unit, additive, true, values, weights);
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

    /**
     * An estimate (FR-MEAS-06): a value only on a day with every measurement it needs, never filled
     * in, and always marked as estimated.
     */
    private MetricSeries estimate(
            String metric, EstimateCatalog.Equation equation, Snapshot snapshot, LocalDate from, LocalDate to) {
        List<DailyValue> values = new ArrayList<>();
        Map<LocalDate, Double> weights = new LinkedHashMap<>();
        double weight = Provenance.ESTIMATED.weight(snapshot.params());
        for (Estimates.Point point : estimatePoints(equation, snapshot)) {
            if (point.date().isBefore(from) || point.date().isAfter(to)) {
                continue;
            }
            values.add(new DailyValue(
                    point.date(), point.value(), ProvenanceMix.of(Provenance.ESTIMATED, 1), false, false));
            weights.put(point.date(), weight);
        }
        return new MetricSeries(
                metric, equation.label() + " (estimated)", equation.unit(), false, true, values, weights);
    }

    /** Every day's estimate for the equation, from the person's readings and profile. */
    static List<Estimates.Point> estimatePoints(EstimateCatalog.Equation equation, Snapshot snapshot) {
        Map<String, List<Reading>> readings = new LinkedHashMap<>();
        for (String key : equation.measurementInputs()) {
            readings.put(key, snapshot.readings(key));
        }
        return Estimates.compute(
                equation,
                snapshot.profile(),
                readings,
                snapshot.readings(SnapshotLoader.WEIGHT),
                EstimateCatalog.standard().weightDays());
    }

    /**
     * The dates a measurement's trend started again from fresh readings (§5.2): a change of
     * definition, a reading after a long gap, or readings well away from an old trend.
     */
    public java.util.NavigableSet<LocalDate> trendRestarts(String key, Snapshot snapshot) {
        java.util.NavigableSet<LocalDate> restarts =
                new java.util.TreeSet<>(model.trendLine(snapshot.readings(key), snapshot.today(), snapshot.params())
                        .restarts());
        Reading last = null;
        for (Reading reading : Reading.firstPerDay(snapshot.readings(key))) {
            if (last != null && last.definitionGroup() != reading.definitionGroup()) {
                restarts.add(reading.date());
            }
            last = reading;
        }
        return restarts;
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
                // A request often asks for the same series more than once (a goal's progress, its
                // metric's state, its label), and a provider reads the database every time.
                List<DailyValue> values = new ArrayList<>(TransactionMemo.get(
                        List.of("metric-daily", snapshot.userId(), metric, from, to),
                        () -> List.copyOf(provider.daily(snapshot.userId(), metric, from, to))));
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
