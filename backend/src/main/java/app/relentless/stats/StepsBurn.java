package app.relentless.stats;

import app.relentless.engine.EngineParams;
import app.relentless.stats.source.Movement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A day's steps as active kcal (§5.4), worked out on their own and in proportion to the steps:
 *
 * <ul>
 *   <li>Steps taken during a gym session or a device's workout are left out: they count there.
 *       They're read from the steps hour by hour, in proportion to how much of each hour the
 *       session took up.
 *   <li>With the day's distance, the rest are walking: km × {@code activity.kcalPerKmPerKg} (0.5,
 *       the net cost of walking) × bodyweight. The distance is shared out in proportion to the steps,
 *       so a longer stride (a faster pace) counts for more. Without it, steps ×
 *       {@code activity.kcalPerStepPerKg} (0.00038, about a 0.76 m stride) × bodyweight.
 *   <li>Floors climbed add {@link #KCAL_PER_FLOOR_PER_KG} each per kg: about 3 m of climbing, at
 *       1.8 ml of oxygen per kg per metre climbed (ACSM) and 5 kcal per litre.
 * </ul>
 *
 * <p>Runs, rides and other workouts a device recorded count with their own burn, which is how
 * speed shows up beyond a walk. Pure, so it's tested without a database.
 *
 * @param kcal the steps' active kcal, or null without steps or a bodyweight
 * @param steps the day's steps
 * @param sessionSteps of those, the steps taken during sessions and left out
 * @param km the distance the counted steps covered, or null when it isn't known
 * @param floors floors climbed, or null
 * @param kg the bodyweight used
 */
public record StepsBurn(Double kcal, double steps, double sessionSteps, Double km, Double floors, double kg) {

    /** Climbing one floor, per kg of bodyweight. */
    public static final double KCAL_PER_FLOOR_PER_KG = 0.027;

    /** Strides outside this range, in metres, mean the day's distance and steps don't belong together. */
    static final double MIN_STRIDE_M = 0.3;

    static final double MAX_STRIDE_M = 1.6;

    public static final StepsBurn NONE = new StepsBurn(null, 0, 0, null, null, 0);

    /** The steps counted: the day's, less those taken during sessions. */
    public double counted() {
        return steps - sessionSteps;
    }

    /** The kcal from walking the counted steps, without the floors. */
    public double walkingKcal(EngineParams p) {
        return km != null ? km * p.kcalPerKmPerKg() * kg : counted() * p.kcalPerStepPerKg() * kg;
    }

    /** The kcal from the floors climbed, or 0. */
    public double floorsKcal() {
        return floors == null ? 0 : floors * KCAL_PER_FLOOR_PER_KG * kg;
    }

    /**
     * @param steps the steps that become kcal (the device's, or set by hand), or null
     * @param kg the bodyweight, or null when there's no weigh-in
     */
    public static StepsBurn of(LocalDate day, ZoneId zone, Double steps, Movement movement, Double kg, EngineParams p) {
        if (steps == null || steps <= 0 || kg == null) {
            return NONE;
        }
        double during = Math.min(steps, sessionSteps(day, zone, steps, movement));
        double counted = steps - during;
        Double km = null;
        Double distance = movement.distanceKm();
        if (distance != null && distance > 0) {
            double stride = distance * 1000 / steps;
            if (stride >= MIN_STRIDE_M && stride <= MAX_STRIDE_M) {
                km = distance * counted / steps;
            }
        }
        Double floors = movement.floors() == null || movement.floors() <= 0 ? null : movement.floors();
        double walking = km != null ? km * p.kcalPerKmPerKg() * kg : counted * p.kcalPerStepPerKg() * kg;
        double climbing = floors == null ? 0 : floors * KCAL_PER_FLOOR_PER_KG * kg;
        return new StepsBurn(Math.round((walking + climbing) * 10) / 10.0, steps, during, km, floors, kg);
    }

    /**
     * The steps taken while a session ran: each hour's steps times the share of the hour the
     * sessions took up, scaled to the day's steps when those were set by hand. 0 without the steps
     * hour by hour.
     */
    static double sessionSteps(LocalDate day, ZoneId zone, double steps, Movement movement) {
        List<Integer> hours = movement.stepsByHour();
        if (hours == null || hours.size() != 24 || movement.sessions().isEmpty()) {
            return 0;
        }
        double byHour = hours.stream().mapToInt(h -> h == null ? 0 : h).sum();
        if (byHour <= 0) {
            return 0;
        }
        Instant midnight = day.atStartOfDay(zone).toInstant();
        double during = 0;
        for (Movement.Window window : merged(movement.sessions())) {
            for (int h = 0; h < 24; h++) {
                Integer count = hours.get(h);
                if (count == null || count <= 0) {
                    continue;
                }
                Instant start = midnight.plusSeconds(h * 3600L);
                Instant end = start.plusSeconds(3600);
                long overlap = Math.min(end.getEpochSecond(), window.end().getEpochSecond())
                        - Math.max(start.getEpochSecond(), window.start().getEpochSecond());
                if (overlap > 0) {
                    during += count * overlap / 3600.0;
                }
            }
        }
        return Math.round(during * steps / byHour);
    }

    /** Overlapping windows as one, so steps aren't left out twice. */
    static List<Movement.Window> merged(List<Movement.Window> windows) {
        List<Movement.Window> sorted = windows.stream()
                .filter(w -> w.start() != null && w.end() != null && w.end().isAfter(w.start()))
                .sorted(Comparator.comparing(Movement.Window::start))
                .toList();
        List<Movement.Window> out = new ArrayList<>();
        for (Movement.Window w : sorted) {
            if (!out.isEmpty() && !w.start().isAfter(out.getLast().end())) {
                Movement.Window last = out.removeLast();
                out.add(new Movement.Window(last.start(), w.end().isAfter(last.end()) ? w.end() : last.end()));
            } else {
                out.add(w);
            }
        }
        return out;
    }
}
