package app.relentless.engine;

/**
 * Which active calories the energy model uses ({@code activity.activeKcalSource}, FR-DEV-06). Keep
 * it consistent: Estimated BMR absorbs the bias of whichever source it's fed.
 */
public enum ActiveKcalSource {
    DEVICE("device"),
    LOGGED("logged"),
    DEVICE_WHEN_AVAILABLE("deviceWhenAvailable");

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

    /** The day's active kcal from this source, or null when it has none. */
    public Double pick(Double device, Double logged) {
        return switch (this) {
            case DEVICE -> device;
            case LOGGED -> logged;
            case DEVICE_WHEN_AVAILABLE -> device != null ? device : logged;
        };
    }
}
