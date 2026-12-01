package app.relentless.stats;

import app.relentless.engine.EngineParams;
import app.relentless.stats.source.Movement;

/**
 * A day's steps as active kcal (§5.4), worked out on their own and in proportion to the steps:
 *
 * <ul>
 *   <li>Every step the devices counted, whenever it was taken and whatever else was going on: steps
 *       during a gym session or a device's workout count here as well as in the workout. The
 *       overlap is accepted rather than worked out (1 Dec 2026).
 *   <li>With the day's distance, they're walking: km × {@code activity.kcalPerKmPerKg} (0.5, the net
 *       cost of walking) × bodyweight, so a longer stride (a faster pace) counts for more. Without
 *       it, steps × {@code activity.kcalPerStepPerKg} (0.00038, about a 0.76 m stride) × bodyweight.
 *   <li>Floors climbed add {@link #KCAL_PER_FLOOR_PER_KG} each per kg: about 3 m of climbing, at
 *       1.8 ml of oxygen per kg per metre climbed (ACSM) and 5 kcal per litre.
 * </ul>
 *
 * <p>Runs, rides and other workouts a device recorded count with their own burn, which is how
 * speed shows up beyond a walk. Pure, so it's tested without a database.
 *
 * @param kcal the steps' active kcal, or null without steps or a bodyweight
 * @param steps the day's steps
 * @param km the distance the steps covered, or null when it isn't known
 * @param floors floors climbed, or null
 * @param kg the bodyweight used
 */
public record StepsBurn(Double kcal, double steps, Double km, Double floors, double kg) {

    /** Climbing one floor, per kg of bodyweight. */
    public static final double KCAL_PER_FLOOR_PER_KG = 0.027;

    /** Strides outside this range, in metres, mean the day's distance and steps don't belong together. */
    static final double MIN_STRIDE_M = 0.3;

    static final double MAX_STRIDE_M = 1.6;

    public static final StepsBurn NONE = new StepsBurn(null, 0, null, null, 0);

    /** The kcal from walking the steps, without the floors. */
    public double walkingKcal(EngineParams p) {
        return km != null ? km * p.kcalPerKmPerKg() * kg : steps * p.kcalPerStepPerKg() * kg;
    }

    /** The kcal from the floors climbed, or 0. */
    public double floorsKcal() {
        return floors == null ? 0 : floors * KCAL_PER_FLOOR_PER_KG * kg;
    }

    /**
     * @param steps the steps that become kcal (the device's, or set by hand), or null
     * @param kg the bodyweight, or null when there's no weigh-in
     */
    public static StepsBurn of(Double steps, Movement movement, Double kg, EngineParams p) {
        if (steps == null || steps <= 0 || kg == null) {
            return NONE;
        }
        Double km = null;
        Double distance = movement.distanceKm();
        if (distance != null && distance > 0) {
            double stride = distance * 1000 / steps;
            if (stride >= MIN_STRIDE_M && stride <= MAX_STRIDE_M) {
                km = distance;
            }
        }
        Double floors = movement.floors() == null || movement.floors() <= 0 ? null : movement.floors();
        StepsBurn burn = new StepsBurn(null, steps, km, floors, kg);
        return new StepsBurn(Math.round((burn.walkingKcal(p) + burn.floorsKcal()) * 10) / 10.0, steps, km, floors, kg);
    }
}
