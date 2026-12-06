package app.relentless.stats;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engine.BmrPoint;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.engine.Reading;
import app.relentless.settings.SettingsService;
import app.relentless.stats.StatsApi.BmrView;
import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.StatsApi.ChartCoverage;
import app.relentless.stats.StatsApi.ChartDay;
import app.relentless.stats.StatsApi.ChartResponse;
import app.relentless.stats.StatsApi.ChartSummary;
import app.relentless.stats.StatsApi.DayResponse;
import app.relentless.stats.StatsApi.DayTile;
import app.relentless.stats.StatsApi.DayTiles;
import app.relentless.stats.StatsApi.MeasureView;
import app.relentless.stats.StatsApi.MetricDays;
import app.relentless.stats.StatsApi.MetricsWithData;
import app.relentless.stats.StatsApi.Mix;
import app.relentless.stats.StatsApi.Nutrition;
import app.relentless.stats.StatsApi.Point;
import app.relentless.stats.StatsApi.StatResponse;
import app.relentless.stats.StatsApi.TargetView;
import app.relentless.stats.StatsApi.TrendPoint;
import app.relentless.stats.StatsApi.TrendResponse;
import app.relentless.stats.StatsApi.WindowView;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.DerivedTargets;
import app.relentless.stats.source.NutritionTotals;
import app.relentless.stats.source.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The generic stats service (SPEC §5.5): one parameterised API that the screens and Claude's tools
 * share, so context, not code, decides which windows and figures matter. Every figure reports its
 * coverage, provenance mix and the parameter set it used, and is null rather than zero when there's
 * no data.
 */
@Service
public class StatsService {

    /** The most tiles one request reads (FR-TRD-09 allows 12 on Today). */
    static final int MAX_TILES = 20;

    /** The most metrics one with-data request checks. */
    static final int MAX_METRICS = 60;

    static final String WAIST = "waist";

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader loader;
    private final Metrics metrics;
    private final EnergyModel model;
    private final ObjectProvider<DerivedTargets> targets;
    private final SettingsService settings;

    StatsService(
            RowLevelSecurity rowLevelSecurity,
            SnapshotLoader loader,
            Metrics metrics,
            EnergyModel model,
            ObjectProvider<DerivedTargets> targets,
            SettingsService settings) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.loader = loader;
        this.metrics = metrics;
        this.model = model;
        this.targets = targets;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public StatResponse stat(UUID userId, String metric, String window, String aggregation, boolean withSeries) {
        rowLevelSecurity.bindUser(userId);
        return stat(loader.load(userId), metric, Window.parse(window), Aggregation.parse(aggregation), withSeries);
    }

    @Transactional(readOnly = true)
    public TrendResponse trend(UUID userId, String metric, String window) {
        rowLevelSecurity.bindUser(userId);
        return trend(loader.load(userId), metric, Window.parse(window));
    }

    /**
     * Several metrics' trends over one window, from one load of the user's data. Metrics the user
     * has nothing for are left out.
     */
    @Transactional(readOnly = true)
    public List<TrendResponse> trends(UUID userId, List<String> metrics, String window) {
        rowLevelSecurity.bindUser(userId);
        return trendsBound(userId, metrics, window);
    }

    /**
     * As {@link #trends}, under the binding the caller's transaction already has: the user's own, or
     * a share a manager reads through (FR-SHR-07), which it never widens.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<TrendResponse> trendsBound(UUID userId, List<String> metrics, String window) {
        Snapshot snapshot = loader.load(userId);
        Window parsed = Window.parse(window);
        List<TrendResponse> out = new ArrayList<>();
        for (String metric : metrics) {
            if (Metrics.isKnown(metric, snapshot)) {
                out.add(trend(snapshot, metric, parsed));
            }
        }
        return out;
    }

    /**
     * The metrics, of those asked about, with a value other than zero on at least one day of the
     * window, with how many days. Unknown metrics and ones with no data are left out.
     */
    @Transactional(readOnly = true)
    public MetricsWithData withData(UUID userId, List<String> wanted, String window) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        ResolvedWindow resolved = snapshot.resolve(Window.parse(window));
        LocalDate to = resolved.to().isAfter(snapshot.today()) ? snapshot.today() : resolved.to();
        List<MetricDays> found = new ArrayList<>();
        for (String metric : wanted.stream().distinct().limit(MAX_METRICS).toList()) {
            if (!Metrics.isKnown(metric, snapshot) || resolved.from().isAfter(to)) {
                continue;
            }
            int days = (int) metrics.series(metric, snapshot, resolved.from(), to).values().stream()
                    .filter(v -> v.value() != 0)
                    .map(DailyValue::date)
                    .distinct()
                    .count();
            if (days > 0) {
                found.add(new MetricDays(metric, days));
            }
        }
        return new MetricsWithData(WindowView.of(resolved), found);
    }

    @Transactional(readOnly = true)
    public DayResponse day(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return day(loader.load(userId), date);
    }

    /** Today's metric tiles for a day, from one snapshot (FR-TRD-09). */
    @Transactional(readOnly = true)
    public DayTiles tiles(UUID userId, LocalDate date, List<String> wanted) {
        rowLevelSecurity.bindUser(userId);
        return tiles(loader.load(userId), date, wanted);
    }

    DayTiles tiles(Snapshot snapshot, LocalDate date, List<String> wanted) {
        List<DayTile> tiles = new ArrayList<>();
        for (String metric : wanted.stream().distinct().limit(MAX_TILES).toList()) {
            if (!Metrics.isKnown(metric, snapshot) || Metrics.isTrend(metric)) {
                continue;
            }
            MetricSeries day = metrics.series(metric, snapshot, date, date);
            var key = Metrics.measurementKey(metric);
            if (key.isPresent()) {
                MeasureView m = measure(snapshot, key.get(), date);
                tiles.add(new DayTile(
                        metric,
                        day.label(),
                        m.unit() != null ? m.unit() : day.unit(),
                        m.value(),
                        false,
                        m.readOn(),
                        m.trend(),
                        null));
                continue;
            }
            DailyValue value = day.values().stream()
                    .filter(v -> v.date().equals(date))
                    .reduce((a, b) -> b)
                    .orElse(null);
            ResolvedWindow week = new ResolvedWindow("last:7@" + date, date.minusDays(6), date);
            Double average = Aggregation.MEAN.apply(
                    metrics.series(metric, snapshot, week.from(), week.to()).complete(), week);
            tiles.add(new DayTile(
                    metric,
                    day.label(),
                    day.unit(),
                    value == null ? null : round(value.value()),
                    value != null && value.partial(),
                    null,
                    null,
                    average == null ? null : round(average)));
        }
        return new DayTiles(date, tiles);
    }

    @Transactional(readOnly = true)
    public ChartResponse bodyEnergy(UUID userId, String window) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        return bodyEnergy(snapshot, snapshot.resolve(Window.parse(window)));
    }

    StatResponse stat(Snapshot snapshot, String metric, Window window, Aggregation aggregation, boolean withSeries) {
        if (Metrics.isSession(metric) && !Metrics.isKnown(metric, snapshot)) {
            throw unknown(metric, snapshot);
        }
        ResolvedWindow resolved = snapshot.resolve(window);
        MetricSeries series = metrics.series(metric, snapshot, resolved.from(), resolved.to());
        List<DailyValue> complete = series.complete();
        LocalDate restart = restartIn(snapshot, metric, resolved);
        List<DailyValue> judged = complete;
        if (restart != null && (aggregation == Aggregation.DELTA || aggregation == Aggregation.SLOPE)) {
            // The trend started again from fresh readings: its jump there isn't a change (§5.2).
            judged = complete.stream().filter(v -> !v.date().isBefore(restart)).toList();
        }
        Double value = aggregation.apply(judged, resolved);
        List<Point> points = withSeries
                ? series.values().stream()
                        .map(v -> new Point(v.date(), round(v.value()), v.partial(), v.reconstructed()))
                        .toList()
                : null;
        return new StatResponse(
                metric,
                series.label(),
                series.unit(),
                aggregation.key(),
                value == null ? null : round(value),
                WindowView.of(resolved),
                StatsApi.round(series.coverage(resolved, snapshot.today()), 3),
                Mix.of(series.mix()),
                complete.size(),
                series.available(),
                points,
                EngineSettings.hash(snapshot.params()),
                confidence(snapshot, metric, resolved, complete),
                restart);
    }

    /**
     * How many readings stand behind a figure, as a tier (FR-COACH-13). A trend counts real readings
     * since it last started again; the smoothed deficit counts the logged days it looks back over;
     * Estimated BMR's tier follows how tightly its data pins it (§5.3), or counts logged days for a
     * method that doesn't say; anything else counts the days with a value.
     */
    FigureConfidence confidence(Snapshot snapshot, String metric, ResolvedWindow window, List<DailyValue> complete) {
        LocalDate end = window.to().isAfter(snapshot.today()) ? snapshot.today() : window.to();
        String noun = FigureConfidence.noun(metric);
        var key = Metrics.measurementKey(metric);
        if (Metrics.isTrend(metric) && key.isPresent()) {
            LocalDate restart = metrics.trendRestarts(key.get(), snapshot).floor(end);
            LocalDate from = restart != null && restart.isAfter(window.from()) ? restart : window.from();
            return FigureConfidence.of(readingDays(snapshot, key.get(), from, end), noun);
        }
        if (metric.startsWith("bmr.")) {
            int logged = loggedDays(snapshot, end.minusDays(snapshot.params().bmrWindowDays() - 1L), end);
            DayResult result = snapshot.timeline().on(end);
            BmrPoint bmr = result == null ? null : result.bmr();
            // A method that says how tightly the data pins the figure is taken at its word.
            return bmr == null || bmr.confidence() == null
                    ? FigureConfidence.of(logged, noun)
                    : RestingBurnExplainer.figureConfidence(bmr, logged);
        }
        if (metric.equals("energy.balanceSmoothed")) {
            return FigureConfidence.of(
                    loggedDays(snapshot, end.minusDays(snapshot.params().energySmoothingDays() - 1L), end), noun);
        }
        return FigureConfidence.of(
                (int) complete.stream().map(DailyValue::date).distinct().count(), noun);
    }

    /** The last date a trend metric started again inside the window (§5.2), or null. */
    private LocalDate restartIn(Snapshot snapshot, String metric, ResolvedWindow window) {
        var key = Metrics.measurementKey(metric);
        if (!Metrics.isTrend(metric) || key.isEmpty()) {
            return null;
        }
        LocalDate end = window.to().isAfter(snapshot.today()) ? snapshot.today() : window.to();
        LocalDate restart = metrics.trendRestarts(key.get(), snapshot).floor(end);
        return restart != null && restart.isAfter(window.from()) ? restart : null;
    }

    private static int readingDays(Snapshot snapshot, String key, LocalDate from, LocalDate to) {
        return (int) snapshot.readings(key).stream()
                .map(Reading::date)
                .filter(d -> !d.isBefore(from) && !d.isAfter(to))
                .distinct()
                .count();
    }

    private static int loggedDays(Snapshot snapshot, LocalDate from, LocalDate to) {
        return (int) snapshot.inputs().subMap(from, true, to, true).values().stream()
                .filter(DayInput::intakeComplete)
                .count();
    }

    /**
     * An unknown metric. For a session metric, it lists the person's own, so the coach can find the
     * right one (FR-TRN-39).
     */
    private static InvalidWindowException unknown(String metric, Snapshot snapshot) {
        if (!Metrics.isSession(metric)) {
            return new InvalidWindowException("Unknown metric " + metric);
        }
        return new InvalidWindowException("Unknown metric " + metric + ". Your session metrics are "
                + String.join(
                        ", ",
                        snapshot.sessions().metrics().stream()
                                .filter(m -> m.type() == null || !m.type().archived())
                                .map(m -> m.name())
                                .toList()));
    }

    TrendResponse trend(Snapshot snapshot, String metric, Window window) {
        ResolvedWindow resolved = snapshot.resolve(window);
        if (!Metrics.isKnown(metric, snapshot)) {
            throw unknown(metric, snapshot);
        }
        // The raw values behind the trend, from the very start so new lows are all-time ones.
        String rawMetric =
                Metrics.measurementKey(metric).map(key -> "measurement." + key).orElse(metric);
        LocalDate start = snapshot.earliest().orElse(resolved.from());
        MetricSeries raw = metrics.series(rawMetric, snapshot, start, snapshot.today());
        List<Reading> readings = raw.complete().stream()
                .map(v -> new Reading(v.date(), null, v.value(), 0, Provenance.PRECISE))
                .toList();
        NavigableMap<LocalDate, Double> trendLine;
        java.util.NavigableSet<LocalDate> restarts = new java.util.TreeSet<>();
        if (Metrics.measurementKey(metric).isPresent()) {
            restarts.addAll(metrics.trendRestarts(Metrics.measurementKey(metric).get(), snapshot));
            MetricSeries trend = metrics.series(
                    "measurement." + Metrics.measurementKey(metric).get() + ".trend",
                    snapshot,
                    start,
                    snapshot.today());
            trendLine = new TreeMap<>();
            trend.values().forEach(v -> trendLine.put(v.date(), v.value()));
        } else {
            var line = model.trendLine(readings, snapshot.today(), snapshot.params());
            trendLine = line.values();
            restarts.addAll(line.restarts());
        }

        NavigableMap<LocalDate, Double> rawByDate = new TreeMap<>();
        raw.complete().forEach(v -> rawByDate.put(v.date(), v.value()));
        List<TrendPoint> points = new ArrayList<>();
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        boolean any = false;
        // Only a new best is called out where one way is better for everyone (FR-TRD-04).
        Metrics.Better better = Metrics.better(metric).orElse(null);
        LocalDate end = resolved.to().isAfter(snapshot.today()) ? snapshot.today() : resolved.to();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            Double value = rawByDate.get(day);
            boolean newLow = false;
            boolean newHigh = false;
            if (value != null) {
                newLow = any && value < low && better != Metrics.Better.HIGHER;
                newHigh = any && value > high && better != Metrics.Better.LOWER;
                low = Math.min(low, value);
                high = Math.max(high, value);
                any = true;
            }
            Double trend = trendLine.get(day);
            if (resolved.contains(day) && (value != null || trend != null)) {
                points.add(new TrendPoint(day, round(value), round(trend), newLow, newHigh));
            }
        }
        List<Double> trends =
                points.stream().map(TrendPoint::trend).filter(t -> t != null).toList();
        Double latest = trends.isEmpty() ? null : trends.getLast();
        // Change and slope run from the last restart inside the window: the jump there isn't a change.
        LocalDate restartedOn = restarts.floor(end);
        LocalDate changeFrom =
                restartedOn != null && restartedOn.isAfter(resolved.from()) ? restartedOn : resolved.from();
        List<Double> sinceRestart = points.stream()
                .filter(p -> p.trend() != null && !p.date().isBefore(changeFrom))
                .map(TrendPoint::trend)
                .toList();
        Double change = sinceRestart.size() < 2 ? null : round(sinceRestart.getLast() - sinceRestart.getFirst());
        List<DailyValue> trendValues = points.stream()
                .filter(p -> p.trend() != null && !p.date().isBefore(changeFrom))
                .map(p -> new DailyValue(p.date(), p.trend(), ProvenanceMix.NONE, false, false))
                .toList();
        Double slope = Aggregation.SLOPE.apply(trendValues, resolved);
        MetricSeries inWindow = metrics.series(rawMetric, snapshot, resolved.from(), resolved.to());
        return new TrendResponse(
                metric,
                Metrics.isTrend(metric) ? raw.label() + " trend" : raw.label(),
                raw.unit(),
                WindowView.of(resolved),
                latest,
                change,
                round(slope),
                trends.isEmpty() ? null : trends.stream().min(Double::compare).orElseThrow(),
                trends.isEmpty() ? null : trends.stream().max(Double::compare).orElseThrow(),
                StatsApi.round(inWindow.coverage(resolved, snapshot.today()), 3),
                Mix.of(inWindow.mix()),
                inWindow.complete().size(),
                raw.available(),
                points,
                EngineSettings.hash(snapshot.params()),
                restartedOn,
                FigureConfidence.of(
                        (int) inWindow.complete().stream()
                                .map(DailyValue::date)
                                .filter(d -> !d.isBefore(changeFrom))
                                .distinct()
                                .count(),
                        FigureConfidence.noun(rawMetric)));
    }

    DayResponse day(Snapshot snapshot, LocalDate date) {
        DayResult result = snapshot.timeline().on(date);
        DayRecord record = snapshot.records().get(date);
        DayStatus status = result == null ? snapshot.status(date) : result.status();
        BmrPoint bmr = result == null ? null : result.bmr();
        NutritionTotals totals = record == null ? null : record.nutrition();
        Double out = result == null ? null : round(result.out());
        // One sum for the budget, its default macros and every screen (D74).
        CalorieBudget budget =
                CalorieBudgets.of(out, totals == null ? null : round(totals.kcal()), ownTargets(snapshot, date));
        return new DayResponse(
                date,
                status,
                status == DayStatus.OPEN,
                totals == null
                        ? null
                        : new Nutrition(
                                round(totals.kcal()),
                                round(totals.proteinG()),
                                round(totals.carbsG()),
                                round(totals.fatG()),
                                round(totals.sugarG()),
                                round(totals.fibreG()),
                                round(totals.alcoholStd())),
                result == null ? null : round(result.activeKcal()),
                snapshot.params().activeKcalSource().setting(),
                bmrView(bmr),
                out,
                result == null ? null : round(result.balance()),
                result == null ? null : round(result.balanceSmoothed()),
                measure(snapshot, SnapshotLoader.WEIGHT, date),
                measure(snapshot, WAIST, date),
                record == null ? null : record.steps(),
                dayTargets(snapshot, date, budget),
                EngineSettings.hash(snapshot.params()),
                activeParts(snapshot.categories(date)),
                budget);
    }

    private static StatsApi.ActiveParts activeParts(EnergyParts.Categories c) {
        return c == null ? null : new StatsApi.ActiveParts(round(c.steps()), round(c.workouts()), round(c.other()));
    }

    /** The body and energy chart from a snapshot, for the preview (FR-ENG-02). */
    public ChartResponse bodyEnergy(Snapshot snapshot, ResolvedWindow window) {
        LocalDate end = window.to().isAfter(snapshot.today()) ? snapshot.today() : window.to();
        List<ChartDay> days = chartDays(snapshot, window, end);
        Integer startKcal = snapshot.params().bmrStartKcal();
        Double startBmr = startKcal != null ? Double.valueOf(startKcal) : startingEstimate(snapshot, window.from());
        return new ChartResponse(
                WindowView.of(window),
                days,
                round(startBmr),
                targets(snapshot, end),
                chartSummary(snapshot, window, end, days),
                chartCoverage(snapshot, window),
                EngineSettings.hash(snapshot.params()),
                snapshot.params().asSettings());
    }

    /**
     * The chart's days in the window. Lows are counted from the first data, before the window, so a
     * day only shows as a new low when it's the lowest yet.
     */
    private List<ChartDay> chartDays(Snapshot snapshot, ResolvedWindow window, LocalDate end) {
        LocalDate start = snapshot.earliest().orElse(window.from());
        NavigableMap<LocalDate, Double> waist = new TreeMap<>();
        Reading.firstPerDay(snapshot.readings(WAIST)).forEach(r -> waist.put(r.date(), r.value()));
        NavigableMap<LocalDate, Double> waistTrend =
                model.trend(snapshot.readings(WAIST), snapshot.today(), snapshot.params());

        List<ChartDay> days = new ArrayList<>();
        double weightLow = Double.POSITIVE_INFINITY;
        double waistLow = Double.POSITIVE_INFINITY;
        for (LocalDate day = start.isBefore(window.from()) ? start : window.from();
                !day.isAfter(end);
                day = day.plusDays(1)) {
            DayResult result = snapshot.timeline().on(day);
            Double weight = result == null ? null : result.weighIn();
            Double waistValue = waist.get(day);
            boolean weightNewLow = weight != null && weight < weightLow && weightLow != Double.POSITIVE_INFINITY;
            boolean waistNewLow = waistValue != null && waistValue < waistLow && waistLow != Double.POSITIVE_INFINITY;
            if (weight != null) {
                weightLow = Math.min(weightLow, weight);
            }
            if (waistValue != null) {
                waistLow = Math.min(waistLow, waistValue);
            }
            if (window.contains(day)) {
                days.add(chartDay(snapshot, day, result, waistValue, waistTrend.get(day), weightNewLow, waistNewLow));
            }
        }
        return days;
    }

    private static ChartDay chartDay(
            Snapshot snapshot,
            LocalDate day,
            DayResult result,
            Double waistValue,
            Double waistTrend,
            boolean weightNewLow,
            boolean waistNewLow) {
        DayStatus status = result == null ? snapshot.status(day) : result.status();
        BmrPoint bmr = result == null ? null : result.bmr();
        DayInput input = snapshot.inputs().get(day);
        return new ChartDay(
                day,
                status,
                input != null && input.intakeComplete(),
                status == DayStatus.RECONSTRUCTED,
                result == null ? null : result.weighIn(),
                result == null ? null : round(result.trendWeight()),
                waistValue,
                round(waistTrend),
                result == null ? null : round(result.balance()),
                result == null ? null : round(result.balanceSmoothed()),
                bmr == null ? null : round(bmr.estimate()),
                bmr != null && bmr.lowConfidence(),
                bmr != null && bmr.leaningOnPrior(),
                StatsApi.BmrConfidence.of(bmr),
                weightNewLow,
                waistNewLow);
    }

    /** The weight's and waist's change over the window, and where resting burn and balance stand at its end. */
    private ChartSummary chartSummary(Snapshot snapshot, ResolvedWindow window, LocalDate end, List<ChartDay> days) {
        // The weight's change runs from the trend's last restart inside the window (§5.2).
        LocalDate restart =
                metrics.trendRestarts(SnapshotLoader.WEIGHT, snapshot).floor(end);
        LocalDate changeFrom = restart != null && restart.isAfter(window.from()) ? restart : window.from();
        ChartDay first = days.stream()
                .filter(d -> d.weightTrend() != null && !d.date().isBefore(changeFrom))
                .findFirst()
                .orElse(null);
        ChartDay last = days.reversed().stream()
                .filter(d -> d.weightTrend() != null)
                .findFirst()
                .orElse(null);
        ChartDay firstWaist =
                days.stream().filter(d -> d.waistTrend() != null).findFirst().orElse(null);
        ChartDay lastWaist = days.reversed().stream()
                .filter(d -> d.waistTrend() != null)
                .findFirst()
                .orElse(null);
        DayResult endResult = snapshot.timeline().on(end);
        return new ChartSummary(
                last == null ? null : last.weightTrend(),
                first == null || last == null || first == last ? null : round(last.weightTrend() - first.weightTrend()),
                lastWaist == null ? null : lastWaist.waistTrend(),
                firstWaist == null || lastWaist == null || firstWaist == lastWaist
                        ? null
                        : round(lastWaist.waistTrend() - firstWaist.waistTrend()),
                endResult == null ? null : round(endResult.bmr().estimate()),
                endResult == null ? null : round(endResult.balanceSmoothed()),
                endResult == null ? null : RestingBurnExplainer.note(endResult.bmr()));
    }

    /** How much of the window has eating, weight and waist logged. */
    private ChartCoverage chartCoverage(Snapshot snapshot, ResolvedWindow window) {
        return new ChartCoverage(
                coverage("intake.kcal", snapshot, window),
                coverage("measurement.weight", snapshot, window),
                coverage("measurement.waist", snapshot, window));
    }

    private double coverage(String metric, Snapshot snapshot, ResolvedWindow window) {
        return StatsApi.round(
                metrics.series(metric, snapshot, window.from(), window.to()).coverage(window, snapshot.today()), 3);
    }

    private static Double startingEstimate(Snapshot snapshot, LocalDate date) {
        DayResult result = snapshot.timeline().on(date);
        if (result == null) {
            result = snapshot.timeline().days().isEmpty()
                    ? null
                    : snapshot.timeline().days().firstEntry().getValue();
        }
        return result == null || result.bmr().prior() == null
                ? null
                : result.bmr().prior().kcal();
    }

    private static BmrView bmrView(BmrPoint bmr) {
        if (bmr == null) {
            return new BmrView(null, false, false, 0, null, null, null, null);
        }
        return new BmrView(
                round(bmr.estimate()),
                bmr.lowConfidence(),
                bmr.leaningOnPrior(),
                StatsApi.round(bmr.coverage(), 3),
                bmr.prior() == null ? null : round(bmr.prior().kcal()),
                StatsApi.BmrConfidence.of(bmr),
                RestingBurnWords.plusMinus(bmr.estimateSd()),
                RestingBurnExplainer.note(bmr));
    }

    private MeasureView measure(Snapshot snapshot, String key, LocalDate date) {
        Reading latest = null;
        for (Reading reading : Reading.firstPerDay(snapshot.readings(key))) {
            if (!reading.date().isAfter(date)) {
                latest = reading;
            }
        }
        Double trend;
        if (key.equals(SnapshotLoader.WEIGHT)) {
            DayResult result = snapshot.timeline().on(date);
            trend = result == null ? null : result.trendWeight();
        } else {
            trend = model.trend(snapshot.readings(key), date, snapshot.params()).get(date);
        }
        return new MeasureView(
                latest == null ? null : latest.value(),
                latest == null ? null : latest.date(),
                round(trend),
                snapshot.entries().measurementUnit(snapshot.userId(), key).orElse(null));
    }

    /** The day's targets, with defaults from its budget for macros without one (FR-TRD-17). */
    private List<TargetView> dayTargets(Snapshot snapshot, LocalDate date, @Nullable CalorieBudget budget) {
        List<Target> own = ownTargets(snapshot, date);
        List<TargetView> views = new ArrayList<>();
        for (Target t : own) {
            views.add(new TargetView(t.name(), t.metric(), t.comparator(), t.value(), t.unit()));
        }
        if (budget != null) {
            UUID userId = snapshot.userId();
            for (Target t : CalorieBudgets.defaultMacros(
                    budget,
                    own,
                    settings.value(userId, "macros.defaultProteinShare").asDouble(),
                    settings.value(userId, "macros.defaultFatShare").asDouble(),
                    settings.value(userId, "macros.fibrePerThousandKcal").asDouble())) {
                views.add(new TargetView(t.name(), t.metric(), t.comparator(), round(t.value()), t.unit(), true));
            }
        }
        return views;
    }

    private List<Target> ownTargets(Snapshot snapshot, LocalDate date) {
        DerivedTargets source = targets.getIfAvailable();
        return source == null ? List.of() : source.activeOn(snapshot.userId(), date);
    }

    private List<TargetView> targets(Snapshot snapshot, LocalDate date) {
        // The context feature provides derived targets (context.targets.StatsTargets).
        DerivedTargets source = targets.getIfAvailable();
        if (source == null) {
            return List.of();
        }
        return source.activeOn(snapshot.userId(), date).stream()
                .map(t -> new TargetView(t.name(), t.metric(), t.comparator(), t.value(), t.unit()))
                .toList();
    }

    static Double round(Double value) {
        return value == null ? null : StatsApi.round(value, 2);
    }
}
