package app.relentless.appversion;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The update check ({@code relentless.app-versions}, SPEC FR-UPD-02, D79).
 *
 * @param latestUrl where {@code relentless-version.json} is published, beside the APKs; unset, the
 *     latest build is never known and nothing nudges
 * @param refresh how long a copy of it is kept before it's read again
 * @param timeout how long reading it may take
 * @param downloads each platform's download, by its id ({@code android}, {@code wear})
 * @param floors each platform's minimum build in configuration, by its id: raised in the same pull
 *     request as a server change older builds can't work with. The console can raise it further.
 */
@ConfigurationProperties("relentless.app-versions")
public record AppVersionProperties(
        @Nullable URI latestUrl,
        Duration refresh,
        Duration timeout,
        Map<String, URI> downloads,
        Map<String, Long> floors) {

    public AppVersionProperties {
        // Left empty, as tests and the end-to-end stack do, it's unset.
        if (latestUrl != null && latestUrl.getHost() == null) {
            latestUrl = null;
        }
        if (refresh == null || refresh.isNegative() || refresh.isZero()) {
            refresh = Duration.ofMinutes(10);
        }
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            timeout = Duration.ofSeconds(5);
        }
        downloads = downloads == null ? Map.of() : Map.copyOf(downloads);
        floors = floors == null ? Map.of() : Map.copyOf(floors);
        for (String id : downloads.keySet()) {
            requirePlatform(id, "downloads");
        }
        for (Map.Entry<String, Long> floor : floors.entrySet()) {
            requirePlatform(floor.getKey(), "floors");
            if (floor.getValue() == null || floor.getValue() < 0) {
                throw new IllegalArgumentException("relentless.app-versions.floors can't be negative");
            }
        }
    }

    private static void requirePlatform(String id, String what) {
        if (AppPlatform.of(id).isEmpty()) {
            throw new IllegalArgumentException("relentless.app-versions." + what + " has an unknown app: " + id);
        }
    }

    /** The minimum build in configuration, or 0 when there's none. */
    long floor(AppPlatform platform) {
        return floors.getOrDefault(platform.id(), 0L);
    }

    @Nullable
    URI download(AppPlatform platform) {
        return downloads.get(platform.id());
    }
}
