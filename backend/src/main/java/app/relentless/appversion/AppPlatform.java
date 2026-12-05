package app.relentless.appversion;

import java.util.Locale;
import java.util.Optional;

/** An app the update check knows (SPEC §4.29): the phone on Android, the watch app, the iPhone. */
public enum AppPlatform {
    ANDROID,
    WEAR,
    IOS;

    /** As the API, the configuration and {@code relentless-version.json} name it. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<AppPlatform> of(String id) {
        for (AppPlatform platform : values()) {
            if (platform.id().equals(id.strip().toLowerCase(Locale.ROOT))) {
                return Optional.of(platform);
            }
        }
        return Optional.empty();
    }
}
