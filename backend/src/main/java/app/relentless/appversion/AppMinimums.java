package app.relentless.appversion;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The minimum build of each app an admin set in the console (SPEC FR-ADM-20), kept for a minute, so
 * the update check reads the database at most once a minute on each server.
 */
@Component
class AppMinimums {

    /** A minimum set in the console. */
    record Set(long build, @Nullable UUID setBy, Instant setAt) {}

    private static final java.time.Duration KEEP = java.time.Duration.ofMinutes(1);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    private volatile Map<AppPlatform, Set> kept = Map.of();
    private volatile @Nullable Instant readAt;

    AppMinimums(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    Map<AppPlatform, Set> all() {
        Instant now = clock.instant();
        Instant last = readAt;
        if (last == null || !now.isBefore(last.plus(KEEP))) {
            kept = read();
            readAt = now;
        }
        return kept;
    }

    /** Sets a platform's minimum, or clears it with null. Takes effect on this server at once. */
    void set(AppPlatform platform, @Nullable Long build, UUID adminId) {
        if (build == null) {
            jdbc.update("delete from app.app_minimum_build where platform = ?", platform.id());
        } else {
            jdbc.update(
                    "insert into app.app_minimum_build (platform, minimum_build, set_by, set_at) values (?, ?, ?, now())"
                            + " on conflict (platform) do update set minimum_build = excluded.minimum_build,"
                            + " set_by = excluded.set_by, set_at = excluded.set_at",
                    platform.id(),
                    build,
                    adminId);
        }
        readAt = null;
    }

    private Map<AppPlatform, Set> read() {
        Map<AppPlatform, Set> read = new EnumMap<>(AppPlatform.class);
        jdbc.query("select platform, minimum_build, set_by, set_at from app.app_minimum_build", rs -> {
            var platform = AppPlatform.of(rs.getString("platform"));
            if (platform.isPresent()) {
                read.put(
                        platform.get(),
                        new Set(
                                rs.getLong("minimum_build"),
                                rs.getObject("set_by", UUID.class),
                                rs.getTimestamp("set_at").toInstant()));
            }
        });
        return Map.copyOf(read);
    }
}
