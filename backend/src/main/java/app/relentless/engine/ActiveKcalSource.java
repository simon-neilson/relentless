package app.relentless.engine;

/**
 * Which active calories the energy model uses ({@code activity.activeKcalSource}, FR-DEV-06). Keep
 * it consistent: Estimated BMR absorbs the bias of whichever source it's fed.
 *
 * <p>{@link #ADDED}, the default, adds the day's burns up: all the day's steps, plus gym sessions
 * and other logged activity, plus workouts the devices recorded on their own, each workout at its
 * whole burn. Steps during a workout, and the resting burn over its minutes, count twice on
 * purpose. The devices' all-day active calories are a floor under the sum. {@link #HIGHEST} takes
 * the highest single figure and adds nothing up. See {@link DayInput#activeKcal}.
 */
public enum ActiveKcalSource {
    DEVICE("device"),
    LOGGED("logged"),
    DEVICE_WHEN_AVAILABLE("deviceWhenAvailable"),
    ADDED("added"),
    HIGHEST("highest");

    private final String setting;

    ActiveKcalSource(String setting) {
        this.setting = setting;
    }

    public String setting() {
        return setting;
    }

    public static ActiveKcalSource fromSetting(String value) {
        if ("combined".equals(value)) {
            // The way of adding up before steps, sessions and device workouts each counted once.
            return ADDED;
        }
        for (ActiveKcalSource source : values()) {
            if (source.setting.equals(value)) {
                return source;
            }
        }
        throw new IllegalArgumentException("Unknown activity.activeKcalSource " + value);
    }

    /**
     * The day's active kcal from this source, or null when it has none. {@link #ADDED} and {@link
     * #HIGHEST} need the steps too, so {@link DayInput#activeKcal} works them out; given only these
     * two figures, added takes the logged figure with the device's as a floor, and highest the larger.
     */
    public Double pick(Double device, Double logged) {
        return switch (this) {
            case DEVICE -> device;
            case LOGGED -> logged;
            case DEVICE_WHEN_AVAILABLE -> device != null ? device : logged;
            case ADDED -> larger(device, logged);
            case HIGHEST -> larger(device, logged);
        };
    }

    /** The larger of two figures, or the one there is; null when neither is. */
    public static Double larger(Double a, Double b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : Math.max(a, b);
    }
}
