package app.relentless.stats;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.engine.DayResult;
import app.relentless.engine.Reading;
import app.relentless.logging.MeasurementTypeCatalog;
import app.relentless.stats.EstimateCatalog.Equation;
import app.relentless.stats.EstimatesApi.EstimateChange;
import app.relentless.stats.EstimatesApi.EstimateCompanion;
import app.relentless.stats.EstimatesApi.EstimateDriver;
import app.relentless.stats.EstimatesApi.EstimateEquation;
import app.relentless.stats.EstimatesApi.EstimateInput;
import app.relentless.stats.EstimatesApi.EstimateLine;
import app.relentless.stats.EstimatesApi.EstimateNeeds;
import app.relentless.stats.EstimatesApi.EstimatePoint;
import app.relentless.stats.EstimatesApi.EstimateResponse;
import app.relentless.stats.EstimatesApi.EstimateScan;
import app.relentless.stats.EstimatesApi.EstimateSummary;
import app.relentless.stats.EstimatesApi.EstimateTerm;
import app.relentless.stats.EstimatesApi.EstimatesResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Estimates worked out from measurements by published equations (FR-MEAS-06 to FR-MEAS-08): the
 * Trends list, one estimate over a window, and what's missing when there's none yet. Never saved as
 * measurements (FR-MEAS-03).
 */
@Service
public class EstimateService {

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader loader;
    private final MeasurementTypeCatalog types;

    EstimateService(RowLevelSecurity rowLevelSecurity, SnapshotLoader loader, MeasurementTypeCatalog types) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.loader = loader;
        this.types = types;
    }

    /** Every equation, with its latest estimate or what's missing. */
    @Transactional(readOnly = true)
    public EstimatesResponse list(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        List<EstimateSummary> out = new ArrayList<>();
        for (Equation equation : EstimateCatalog.standard().all()) {
            List<Estimates.Point> points = Metrics.estimatePoints(equation, snapshot);
            out.add(new EstimateSummary(
                    equation(equation),
                    points.isEmpty() ? null : point(points.getLast()),
                    needs(equation, snapshot, points)));
        }
        return new EstimatesResponse(out);
    }

    /** One equation's estimates over a window, with the change, the drivers and its companion. */
    @Transactional(readOnly = true)
    public EstimateResponse estimate(UUID userId, String key, String window) {
        rowLevelSecurity.bindUser(userId);
        Equation equation =
                EstimateCatalog.standard().find(key).orElseThrow(() -> Problems.notFound("No such estimate"));
        Snapshot snapshot = loader.load(userId);
        ResolvedWindow resolved = snapshot.resolve(Window.parse(window));
        LocalDate to = resolved.to().isAfter(snapshot.today()) ? snapshot.today() : resolved.to();
        List<Estimates.Point> all = Metrics.estimatePoints(equation, snapshot);
        List<Estimates.Point> in = all.stream()
                .filter(p -> !p.date().isBefore(resolved.from()) && !p.date().isAfter(to))
                .toList();
        Estimates.Point latest = all.stream()
                .filter(p -> !p.date().isAfter(to))
                .reduce((a, b) -> b)
                .orElse(null);
        EstimateCompanion companion = equation.companion() == null
                ? null
                : EstimateCatalog.standard()
                        .find(equation.companion())
                        .map(c -> {
                            Estimates.Point last = Metrics.estimatePoints(c, snapshot).stream()
                                    .filter(p -> !p.date().isAfter(to))
                                    .reduce((a, b) -> b)
                                    .orElse(null);
                            return new EstimateCompanion(
                                    c.key(),
                                    c.label(),
                                    c.unit(),
                                    c.decimals(),
                                    last == null ? null : point(last),
                                    lines(c));
                        })
                        .orElse(null);
        List<EstimateScan> scans = new ArrayList<>();
        if (equation.compareWith() != null) {
            for (Reading reading : Reading.firstPerDay(snapshot.readings(equation.compareWith()))) {
                if (!reading.date().isBefore(resolved.from()) && !reading.date().isAfter(to)) {
                    scans.add(new EstimateScan(reading.date(), reading.value()));
                }
            }
        }
        return new EstimateResponse(
                equation(equation),
                StatsApi.WindowView.of(resolved),
                in.stream().map(this::point).toList(),
                latest == null ? null : point(latest),
                change(in),
                mayBeMuscle(equation, in, snapshot),
                companion,
                scans,
                needs(equation, snapshot, all));
    }

    // --- Views ---

    EstimateEquation equation(Equation e) {
        return new EstimateEquation(
                e.key(),
                e.metric(),
                e.label(),
                e.unit(),
                e.decimals(),
                e.about().strip(),
                e.source(),
                strip(e.sourceNote()),
                strip(e.population()),
                strip(e.errorNote()),
                lines(e),
                e.measurementInputs().stream().map(this::input).toList());
    }

    EstimatePoint point(Estimates.Point p) {
        return new EstimatePoint(
                p.date(),
                p.value(),
                p.low(),
                p.high(),
                p.terms().stream()
                        .map(t -> new EstimateTerm(
                                t.input(),
                                label(t.input()),
                                t.coefficient(),
                                t.value(),
                                unit(t.input()),
                                t.measuredOn(),
                                t.contribution()))
                        .toList(),
                p.cautions().stream().map(Enum::name).toList());
    }

    private EstimateInput input(String key) {
        return types.find(key)
                .map(seed -> new EstimateInput(
                        key, seed.label(), seed.unit(), seed.definition().what(), seed.purpose()))
                .orElse(new EstimateInput(key, label(key), null, null, null));
    }

    private EstimateNeeds needs(Equation equation, Snapshot snapshot, List<Estimates.Point> points) {
        Map<String, List<Reading>> readings = new LinkedHashMap<>();
        for (String key : equation.measurementInputs()) {
            readings.put(key, snapshot.readings(key));
        }
        Estimates.Needs needs = Estimates.needs(equation, snapshot.profile(), readings, points, snapshot.today());
        return new EstimateNeeds(
                needs.profile(),
                needs.measurements().stream().map(this::input).toList(),
                needs.noDayWithAll(),
                needs.underAge());
    }

    /** From the first estimate in the window to the last, split into what each input moved it by. */
    static EstimateChange change(List<Estimates.Point> points) {
        if (points.size() < 2) {
            return null;
        }
        Estimates.Point first = points.getFirst();
        Estimates.Point last = points.getLast();
        List<EstimateDriver> drivers = new ArrayList<>();
        for (Estimates.Term end : last.terms()) {
            Estimates.Term start = first.terms().stream()
                    .filter(t -> t.input().equals(end.input()))
                    .findFirst()
                    .orElse(null);
            if (start == null || end.contribution() == null || start.contribution() == null) {
                continue;
            }
            drivers.add(new EstimateDriver(
                    end.input(),
                    label(end.input()),
                    end.value() - start.value(),
                    unit(end.input()),
                    end.contribution() - start.contribution()));
        }
        return new EstimateChange(first.date(), last.date(), last.value() - first.value(), drivers);
    }

    /**
     * Whether part of a fall may be muscle: the input that stands for fat under the skin grew by at
     * least the equation's muscleRise while the weight trend held or fell (FR-MEAS-07).
     */
    static boolean mayBeMuscle(Equation equation, List<Estimates.Point> points, Snapshot snapshot) {
        if (equation.lowersWithMuscle() == null || points.size() < 2) {
            return false;
        }
        Double grew = grew(equation.lowersWithMuscle(), points.getFirst(), points.getLast());
        if (grew == null || grew < equation.muscleRise()) {
            return false;
        }
        DayResult start = snapshot.timeline().on(points.getFirst().date());
        DayResult end = snapshot.timeline().on(points.getLast().date());
        if (start == null || end == null || start.trendWeight() == null || end.trendWeight() == null) {
            return false;
        }
        return end.trendWeight() <= start.trendWeight();
    }

    private static Double grew(String input, Estimates.Point first, Estimates.Point last) {
        Double from = first.terms().stream()
                .filter(t -> t.input().equals(input))
                .map(Estimates.Term::value)
                .findFirst()
                .orElse(null);
        Double to = last.terms().stream()
                .filter(t -> t.input().equals(input))
                .map(Estimates.Term::value)
                .findFirst()
                .orElse(null);
        return from == null || to == null ? null : to - from;
    }

    private static List<EstimateLine> lines(Equation e) {
        return e.lines().stream()
                .map(l -> new EstimateLine(l.value(), l.label()))
                .toList();
    }

    /** An input's label: the seeded type's, or for a profile input its plain name. */
    static String label(String input) {
        return switch (input) {
            case "age" -> "Age";
            case "height" -> "Height";
            case "bmi" -> "BMI";
            default -> SEEDS.find(input).map(MeasurementTypeCatalog.Seed::label).orElse(input.replace('_', ' '));
        };
    }

    static String unit(String input) {
        return switch (input) {
            case "age" -> "years";
            case "height" -> "cm";
            case "bmi" -> "kg/m²";
            default -> SEEDS.find(input).map(MeasurementTypeCatalog.Seed::unit).orElse(null);
        };
    }

    private static final MeasurementTypeCatalog SEEDS = new MeasurementTypeCatalog();

    static void check(EstimateCatalog catalog, MeasurementTypeCatalog types) {
        for (Equation equation : catalog.all()) {
            for (String key : equation.measurementInputs()) {
                if (types.find(key).isEmpty()) {
                    throw new IllegalStateException(EstimateCatalog.RESOURCE + ": " + equation.key() + " needs " + key
                            + ", which isn't a seeded measurement type");
                }
            }
            if (equation.compareWith() != null
                    && types.find(equation.compareWith()).isEmpty()) {
                throw new IllegalStateException(EstimateCatalog.RESOURCE + ": " + equation.key() + " compares with "
                        + equation.compareWith() + ", which isn't a seeded measurement type");
            }
        }
    }

    private static String strip(String text) {
        return text == null ? null : text.strip();
    }
}
