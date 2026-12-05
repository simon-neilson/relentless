package app.relentless.engine;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Runs the whole calculation: trend weight (§5.2), Estimated BMR (§5.3) and the daily energy balance
 * with its smoothed deficit (§5.4). Deterministic and free of I/O, so the same inputs and parameters
 * always give the same results.
 *
 * <p>Nothing derived is stored: every figure is worked out again from the raw entries, so a change
 * to a parameter, an entry or an override is reflected back to the earliest day it affects
 * (FR-ENG-03).
 */
public final class EnergyModel {

    private final Map<String, TrendMethod> trendMethods;
    private final Map<String, BmrMethod> bmrMethods;

    public EnergyModel(Collection<TrendMethod> trendMethods, Collection<BmrMethod> bmrMethods) {
        this.trendMethods = trendMethods.stream().collect(Collectors.toMap(TrendMethod::name, Function.identity()));
        this.bmrMethods = bmrMethods.stream().collect(Collectors.toMap(BmrMethod::name, Function.identity()));
    }

    /** The model with every built-in method. */
    public static EnergyModel standard() {
        return new EnergyModel(
                List.of(new EwmaTrend(), new RollingMeanTrend()), List.of(new EvidenceBmr(), new WindowedBmr()));
    }

    public Set<String> trendMethodNames() {
        return Set.copyOf(trendMethods.keySet());
    }

    public Set<String> bmrMethodNames() {
        return Set.copyOf(bmrMethods.keySet());
    }

    public TrendMethod trendMethod(String name) {
        TrendMethod method = trendMethods.get(name);
        if (method == null) {
            throw new IllegalArgumentException("No trend method called " + name);
        }
        return method;
    }

    public BmrMethod bmrMethod(String name) {
        BmrMethod method = bmrMethods.get(name);
        if (method == null) {
            throw new IllegalArgumentException("No Estimated BMR method called " + name);
        }
        return method;
    }

    /**
     * The settings that only other Estimated BMR methods read, so they do nothing while {@code name}
     * is the method in use.
     */
    public Set<String> bmrSettingsUnusedBy(String name) {
        Set<String> unused = new TreeSet<>();
        bmrMethods.forEach((other, method) -> {
            if (!other.equals(name)) {
                unused.addAll(method.ownSettings());
            }
        });
        BmrMethod inUse = bmrMethods.get(name);
        if (inUse != null) {
            unused.removeAll(inUse.ownSettings());
        }
        return unused;
    }

    /** Trend for any measurement, with the configured method (§5.2). */
    public NavigableMap<LocalDate, Double> trend(List<Reading> readings, LocalDate to, EngineParams params) {
        return trendLine(readings, to, params).values();
    }

    /** Trend for any measurement with the dates it started again (§5.2). */
    public TrendLine trendLine(List<Reading> readings, LocalDate to, EngineParams params) {
        return trendMethod(params.trendMethod()).line(Reading.firstPerDay(readings), to, params);
    }

    /**
     * Every day's results from the first day with data up to {@code to}. Unlogged days don't count as
     * data, so adding one never changes anything.
     */
    public Timeline run(EngineInputs inputs, EngineParams params, LocalDate to) {
        NavigableMap<LocalDate, DayInput> days = new TreeMap<>();
        for (DayInput day : inputs.days()) {
            if (days.put(day.date(), day) != null) {
                throw new IllegalArgumentException("Two inputs for " + day.date());
            }
        }
        List<Reading> weighIns = Reading.firstPerDay(inputs.weighIns());
        LocalDate from = firstDataDate(days, weighIns);
        if (from == null || from.isAfter(to)) {
            return Timeline.empty(params);
        }

        TrendLine line = trendMethod(params.trendMethod()).line(weighIns, to, params);
        NavigableMap<LocalDate, Double> trend = line.values();
        NavigableSet<LocalDate> weighInDates = new TreeSet<>();
        NavigableSet<LocalDate> trendRestarts = new TreeSet<>(line.restarts());
        Map<LocalDate, Double> weighInByDate = new TreeMap<>();
        Reading last = null;
        for (Reading reading : weighIns) {
            weighInDates.add(reading.date());
            weighInByDate.put(reading.date(), reading.value());
            if (last != null && last.definitionGroup() != reading.definitionGroup()) {
                trendRestarts.add(reading.date());
            }
            last = reading;
        }
        BmrInputs bmrInputs = new BmrInputs(
                days, trend, weighInDates, measured(inputs.weighIns()), trendRestarts, inputs.profile(), from, to);
        NavigableMap<LocalDate, BmrPoint> bmr = bmrMethod(params.bmrMethod()).estimate(bmrInputs, params);

        NavigableMap<LocalDate, DayResult> results = new TreeMap<>();
        NavigableMap<LocalDate, Double> completeBalances = new TreeMap<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            DayInput input = bmrInputs.day(day);
            BmrPoint point = bmr.get(day);
            Double intake = input.intake();
            Double active = input.activeKcal(params);
            Double out = point.estimate() == null ? null : point.estimate() + (active == null ? 0 : active);
            Double balance = intake == null || out == null ? null : intake - out;
            if (balance != null && input.status().isComplete()) {
                completeBalances.put(day, balance);
            }
            Collection<Double> window = completeBalances
                    .subMap(day.minusDays(params.energySmoothingDays() - 1L), true, day, true)
                    .values();
            Double smoothed = window.isEmpty()
                    ? null
                    : window.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
            results.put(
                    day,
                    new DayResult(
                            day,
                            input.status(),
                            intake,
                            active,
                            weighInByDate.get(day),
                            trend.get(day),
                            point,
                            out,
                            balance,
                            smoothed,
                            window.size()));
        }
        return new Timeline(results, params);
    }

    /**
     * Each date's measured weigh-in, the first that day. A reading filled in later from recall isn't
     * one: it's left out even on a day with nothing else.
     */
    public static NavigableMap<LocalDate, Reading> measured(List<Reading> weighIns) {
        NavigableMap<LocalDate, Reading> byDate = new TreeMap<>();
        List<Reading> taken = weighIns.stream()
                .filter(reading -> reading.provenance() != Provenance.RECONSTRUCTED)
                .toList();
        for (Reading reading : Reading.firstPerDay(taken)) {
            byDate.put(reading.date(), reading);
        }
        return byDate;
    }

    private static LocalDate firstDataDate(NavigableMap<LocalDate, DayInput> days, List<Reading> weighIns) {
        LocalDate first = weighIns.isEmpty() ? null : weighIns.getFirst().date();
        for (DayInput day : days.values()) {
            boolean hasData = day.intakeKcal() != null
                    || day.status().isComplete()
                    || day.deviceActiveKcal() != null
                    || day.loggedActiveKcal() != null;
            if (hasData) {
                if (first == null || day.date().isBefore(first)) {
                    first = day.date();
                }
                break;
            }
        }
        return first;
    }
}
