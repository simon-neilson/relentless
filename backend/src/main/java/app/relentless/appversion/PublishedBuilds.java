package app.relentless.appversion;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The latest published build of each app, from {@code relentless-version.json} on the
 * {@code latest-android} release (SPEC FR-UPD-02). Read at most once per refresh and kept; when it
 * can't be read, the last copy stands, and with none the latest isn't known.
 */
@Component
class PublishedBuilds {

    private static final Logger log = LoggerFactory.getLogger(PublishedBuilds.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_BYTES = 16 * 1024;

    /** A published build. */
    record Published(
            long build,
            @Nullable String version,
            @Nullable String commit,
            @Nullable Instant builtAt) {}

    private final AppVersionProperties properties;
    private final Clock clock;
    private final Function<URI, @Nullable String> fetch;

    private volatile Map<AppPlatform, Published> builds = Map.of();
    private volatile @Nullable Instant readAt;

    @Autowired
    PublishedBuilds(AppVersionProperties properties, Clock clock) {
        this(properties, clock, httpFetch(properties));
    }

    PublishedBuilds(AppVersionProperties properties, Clock clock, Function<URI, @Nullable String> fetch) {
        this.properties = properties;
        this.clock = clock;
        this.fetch = fetch;
    }

    Optional<Published> latest(AppPlatform platform) {
        refreshIfDue();
        return Optional.ofNullable(builds.get(platform));
    }

    /** Uses these as the latest, until the next read: for tests, which read nothing published. */
    void remember(Map<AppPlatform, Published> latest) {
        builds = Map.copyOf(latest);
    }

    private void refreshIfDue() {
        URI url = properties.latestUrl();
        if (url == null) {
            return;
        }
        Instant now = clock.instant();
        Instant last = readAt;
        if (last != null && now.isBefore(last.plus(properties.refresh()))) {
            return;
        }
        synchronized (this) {
            last = readAt;
            if (last != null && now.isBefore(last.plus(properties.refresh()))) {
                return;
            }
            // Set first, so a failure isn't tried again on every request until the next refresh.
            readAt = now;
            String body = fetch.apply(url);
            if (body != null) {
                Map<AppPlatform, Published> read = parse(body);
                if (!read.isEmpty()) {
                    builds = read;
                }
            }
        }
    }

    /** Reads {@code relentless-version.json}: one object per app, by its id. Anything else is passed over. */
    static Map<AppPlatform, Published> parse(String body) {
        Map<AppPlatform, Published> read = new EnumMap<>(AppPlatform.class);
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (RuntimeException e) {
            log.warn("relentless-version.json isn't JSON; keeping the last copy");
            return read;
        }
        if (root == null || !root.isObject()) {
            return read;
        }
        for (AppPlatform platform : AppPlatform.values()) {
            JsonNode app = root.get(platform.id());
            if (app == null || !app.isObject()) {
                continue;
            }
            JsonNode build = app.get("versionCode");
            if (build == null || !build.canConvertToLong() || build.asLong() <= 0) {
                continue;
            }
            read.put(
                    platform,
                    new Published(build.asLong(), text(app, "versionName"), text(app, "commit"), instant(app)));
        }
        return read;
    }

    private static @Nullable String text(JsonNode app, String field) {
        JsonNode value = app.get(field);
        if (value == null || !value.isString()) {
            return null;
        }
        String text = value.asString().strip();
        return text.isEmpty() || text.length() > 40 ? null : text;
    }

    private static @Nullable Instant instant(JsonNode app) {
        String text = text(app, "builtAt");
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Function<URI, @Nullable String> httpFetch(AppVersionProperties properties) {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(properties.timeout())
                .build();
        return url -> {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .timeout(properties.timeout())
                    .header("Accept", "application/json")
                    .header("User-Agent", "Relentless update check")
                    .GET()
                    .build();
            try {
                HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200 || response.body().length > MAX_BYTES) {
                    log.warn("relentless-version.json answered {}; keeping the last copy", response.statusCode());
                    return null;
                }
                return new String(response.body(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException e) {
                log.warn(
                        "relentless-version.json couldn't be read ({}); keeping the last copy",
                        e.getClass().getSimpleName());
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        };
    }
}
