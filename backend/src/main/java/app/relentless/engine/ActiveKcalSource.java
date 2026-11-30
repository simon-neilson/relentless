package app.relentless.engine;

/**
 * Which active calories the energy model uses ({@code activity.activeKcalSource}, FR-DEV-06). Keep
 * it consistent: Estimated BMR absorbs the bias of whichever source it's fed.
 *
 * <p>{@link #COMBINED}, the default, counts every kind of burn once: the larger of the device's
 * active calories and the day's steps worked as calories, plus logged activities on top (a gym
 * session only by what it adds to the watch's own figure for it, which the device total already
 * holds). See {@link DayInput#activeKcal}.
 */
public enum ActiveKcalSource {
    DEVICE("device"),
    LOGGED("logged"),
    DEVICE_WHEN_AVAILABLE("deviceWhenAvailable"),
    COMBINED("combined");

    private final String setting;

    ActiveKcalSource(String setting) {
        this.setting = setting;
    }

    public String setting() {
        return setting;
    }

    public static ActiveKcalSource fromSetting(String value) {
        for (ActiveKcalSource source : values()) {
            if (source.setting.equals(value)) {
                return source;
            }
        }
        throw new IllegalArgumentException("Unknown activity.activeKcalSource " + value);
    }

    /**
     * The day's active kcal from this source, or null when it has none. {@link #COMBINED} needs more
     * than these two figures, so {@link DayInput#activeKcal} works it out; given only these, it adds
     * them up.
     */
    public Double pick(Double device, Double logged) {
        return switch (this) {
            case DEVICE -> device;
            case LOGGED -> logged;
            case DEVICE_WHEN_AVAILABLE -> device != null ? device : logged;
            case COMBINED -> device == null && logged == null ? null : nz(device) + nz(logged);
        };
    }

    private static double nz(Double value) {
        return value == null ? 0 : value;
    }
}
