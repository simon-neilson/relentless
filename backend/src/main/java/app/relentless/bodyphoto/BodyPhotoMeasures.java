package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChange;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoCircumference;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Comparisons and centimetres from body photo figures (FR-PHOTO-06). Pure: the service gives it the
 * figures and the tape measurements.
 */
final class BodyPhotoMeasures {

    private BodyPhotoMeasures() {}

    /** Photo levels with a matching tape measurement type, by the type's key. */
    static final Map<String, String> SITES = Map.of(
            "waist", "waist",
            "hips", "hip",
            "chest", "chest",
            "thigh", "thigh",
            "neck", "neck");

    /**
     * Without tape calibration, an ellipse from width and depth can be off by this share of the true
     * circumference, because a body isn't an ellipse. Calibration replaces it with the spread of your
     * own tape-to-photo factors.
     */
    static final double SHAPE_UNCERTAINTY = 0.06;

    /**
     * How much a tape measurement may drift from the photo's day, as a share of it per day apart: a
     * waist moves with meals and water, so a tape measurement days away calibrates less well.
     */
    static final double TAPE_DRIFT_PER_DAY = 0.005;

    /** How many recent tape-and-photo pairs a site's factor averages. */
    static final int CALIBRATION_PAIRS = 5;

    /** The change in each level measured in both, later against earlier. */
    static List<BodyPhotoChange> changes(BodyFigures earlier, BodyFigures later) {
        List<BodyPhotoChange> out = new ArrayList<>();
        for (String level : BodyFigures.Level.NAMES) {
            BodyFigures.Level a = earlier.levels().get(level);
            BodyFigures.Level b = later.levels().get(level);
            if (a == null || b == null || a.ratio() == null || b.ratio() == null || a.ratio() <= 0) {
                continue;
            }
            double percent = (b.ratio() / a.ratio() - 1) * 100;
            double plusMinus = 100 * Math.hypot(a.plusMinus() / a.ratio(), b.plusMinus() / b.ratio());
            out.add(new BodyPhotoChange(
                    level,
                    BodyPhotoProcessor.round(percent, 2),
                    BodyPhotoProcessor.round(plusMinus, 2),
                    Math.abs(percent) > plusMinus));
        }
        return out;
    }

    /** A tape measurement in centimetres. */
    record Tape(String typeKey, LocalDate on, double cm) {}

    /** A day's front (or back) and side figures. */
    record Pair(LocalDate on, BodyFigures facing, BodyFigures side) {}

    /**
     * The perimeter of an ellipse with these full width and depth (Ramanujan's approximation), in the
     * same units.
     */
    static double ellipse(double width, double depth) {
        double a = width / 2;
        double b = depth / 2;
        return Math.PI * (3 * (a + b) - Math.sqrt((3 * a + b) * (a + 3 * b)));
    }

    /**
     * Circumferences for one day's pair. A site's tape factor (tape ÷ photo ellipse, in centimetres per
     * height) comes from earlier and same-day pairs with a tape measurement within {@code
     * calibrationDays}; without one, the profile height scales it.
     *
     * @param all every pair, oldest first, for calibration
     * @param heightCm the profile height, or null
     */
    static List<BodyPhotoCircumference> circumferences(
            Pair pair, List<Pair> all, List<Tape> tapes, Double heightCm, int calibrationDays) {
        List<BodyPhotoCircumference> out = new ArrayList<>();
        for (String level : BodyFigures.Level.NAMES) {
            String site = SITES.get(level);
            if (site == null) {
                continue;
            }
            Optional<double[]> here = ellipse(pair, level);
            if (here.isEmpty()) {
                continue;
            }
            double ratio = here.get()[0];
            double ratioPm = here.get()[1];
            List<Double> factors = new ArrayList<>();
            List<Long> apart = new ArrayList<>();
            for (Pair other : all) {
                if (other.on().isAfter(pair.on())) {
                    continue;
                }
                Optional<double[]> e = ellipse(other, level);
                Optional<Tape> tape = nearest(tapes, site, other.on(), calibrationDays);
                if (e.isPresent() && tape.isPresent() && e.get()[0] > 0) {
                    factors.add(tape.get().cm() / e.get()[0]);
                    apart.add(Math.abs(
                            ChronoUnit.DAYS.between(other.on(), tape.get().on())));
                }
            }
            int keep = Math.max(0, factors.size() - CALIBRATION_PAIRS);
            List<Double> recent = factors.subList(keep, factors.size());
            double meanApart = apart.subList(keep, apart.size()).stream()
                    .mapToLong(Long::longValue)
                    .average()
                    .orElse(0);
            double cm;
            double pm;
            if (!recent.isEmpty()) {
                double k = recent.stream()
                        .mapToDouble(Double::doubleValue)
                        .average()
                        .orElseThrow();
                double spread = recent.size() > 1 ? sd(recent) / Math.sqrt(recent.size()) : k * SHAPE_UNCERTAINTY / 2;
                cm = k * ratio;
                // Tape measurements days from their photos calibrate less well (Simon, 1 Dec 2026).
                pm = Math.hypot(Math.hypot(k * ratioPm, ratio * spread), cm * TAPE_DRIFT_PER_DAY * meanApart);
            } else if (heightCm != null) {
                cm = heightCm * ratio;
                pm = Math.hypot(heightCm * ratioPm, cm * SHAPE_UNCERTAINTY);
            } else {
                continue;
            }
            out.add(new BodyPhotoCircumference(
                    site,
                    BodyPhotoProcessor.round(cm, 1),
                    BodyPhotoProcessor.round(pm, 1),
                    !recent.isEmpty(),
                    recent.size()));
        }
        return out;
    }

    /** The ellipse from a pair at one level, as a fraction of height, with its ±. */
    private static Optional<double[]> ellipse(Pair pair, String level) {
        BodyFigures.Level w = pair.facing().levels().get(level);
        BodyFigures.Level d = pair.side().levels().get(level);
        if (w == null || d == null || w.ratio() == null || d.ratio() == null) {
            return Optional.empty();
        }
        double c = ellipse(w.ratio(), d.ratio());
        // A circle's perimeter changes by π/2 for each unit of width or depth.
        double pm = Math.PI / 2 * Math.hypot(w.plusMinus(), d.plusMinus());
        return Optional.of(new double[] {c, pm});
    }

    private static Optional<Tape> nearest(List<Tape> tapes, String site, LocalDate on, int days) {
        return tapes.stream()
                .filter(t -> t.typeKey().equals(site))
                .filter(t -> Math.abs(ChronoUnit.DAYS.between(on, t.on())) <= days)
                .min(Comparator.comparingLong(t -> Math.abs(ChronoUnit.DAYS.between(on, t.on()))));
    }

    private static double sd(List<Double> values) {
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double sum = 0;
        for (double v : values) {
            sum += (v - mean) * (v - mean);
        }
        return Math.sqrt(sum / (values.size() - 1));
    }

    /** A tape value in centimetres, or empty for a unit that isn't a length. */
    static Optional<Double> toCm(BigDecimal value, String unit) {
        if (value == null || unit == null) {
            return Optional.empty();
        }
        double v = value.doubleValue();
        return switch (unit.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "cm" -> Optional.of(v);
            case "mm" -> Optional.of(v / 10);
            case "m" -> Optional.of(v * 100);
            case "in", "inch", "inches", "\"" -> Optional.of(v * 2.54);
            default -> Optional.empty();
        };
    }
}
