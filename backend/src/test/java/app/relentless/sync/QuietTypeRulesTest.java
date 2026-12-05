package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** When a data type has gone quiet, and when the user is ignoring it (FR-DEV-07). */
class QuietTypeRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void aTypeWithARegistryLimitUsesIt() {
        assertThat(SyncStatusService.quietAfter(type(36), 0, 0)).isEqualTo(Duration.ofHours(36));
        assertThat(SyncStatusService.quietAfter(type(36), 60, 59 * 86_400L)).isEqualTo(Duration.ofHours(36));
    }

    @Test
    void anyOtherTypeLearnsItsRhythm() {
        // Weighed every day for 30 days: quiet after three days.
        assertThat(SyncStatusService.quietAfter(type(null), 30, 29 * 86_400L)).isEqualTo(Duration.ofDays(3));
        // Weighed weekly for 8 weeks: quiet after three weeks.
        assertThat(SyncStatusService.quietAfter(type(null), 9, 56 * 86_400L)).isEqualTo(Duration.ofDays(21));
        // Several readings a day still waits at least two days.
        assertThat(SyncStatusService.quietAfter(type(null), 5, 2 * 86_400L)).isEqualTo(Duration.ofDays(2));
    }

    @Test
    void tooLittleHistoryIsNeverQuiet() {
        assertThat(SyncStatusService.quietAfter(type(null), 3, 20 * 86_400L)).isNull();
        assertThat(SyncStatusService.quietAfter(type(null), 0, 0)).isNull();
    }

    @Test
    void quietIsStaleOnlyOnceTheLimitHasPassed() {
        Duration limit = Duration.ofDays(3);
        assertThat(health(NOW.minus(Duration.ofDays(2)), limit)).isEqualTo(SyncApi.TypeHealth.OK);
        assertThat(health(NOW.minus(Duration.ofDays(4)), limit)).isEqualTo(SyncApi.TypeHealth.STALE);
        assertThat(health(NOW.minus(Duration.ofDays(400)), null)).isEqualTo(SyncApi.TypeHealth.OK);
    }

    @Test
    void anIgnoredTypeIsIgnoredUntilNewerDataArrives() {
        Instant through = NOW.minus(Duration.ofDays(5));
        HealthSyncState state = new HealthSyncState(java.util.UUID.randomUUID(), Hub.HEALTH_CONNECT, "heartRate");
        assertThat(SyncStatusService.isIgnored(state, through)).isFalse();

        state.ignoreThrough(through);
        assertThat(SyncStatusService.isIgnored(state, through)).isTrue();
        // A newer record ends it, from any device.
        assertThat(SyncStatusService.isIgnored(state, through.plusSeconds(1))).isFalse();

        state.stopIgnoring();
        assertThat(SyncStatusService.isIgnored(state, through)).isFalse();
    }

    @Test
    void sourcesAreListedNewestFirstPerType() {
        var rows = List.<ExternalRefRepository.TypeSourceRow>of(
                row("steps", "Phone A", "com.example.health", 100),
                row("steps", "Phone B", "com.example.health", 200),
                row("weight", null, "com.example.scales", 50));

        var sources = SyncStatusService.sources(rows, new SourceNames());

        assertThat(sources.get("steps")).extracting(SyncApi.TypeSource::device).containsExactly("Phone B", "Phone A");
        assertThat(sources.get("weight")).singleElement().satisfies(s -> {
            assertThat(s.device()).isNull();
            assertThat(s.app()).isEqualTo("com.example.scales");
            assertThat(s.firstArrivedAt()).isEqualTo(Instant.ofEpochSecond(40));
            assertThat(s.lastArrivedAt()).isEqualTo(Instant.ofEpochSecond(50));
            assertThat(s.name()).isEqualTo("com.example.scales");
        });
        assertThat(sources.get("steps")).extracting(SyncApi.TypeSource::name).containsExactly("Phone B", "Phone A");
    }

    private static SyncApi.TypeHealth health(Instant newest, @Nullable Duration limit) {
        return SyncStatusService.health(true, DefaultState.ENABLED, null, 10, newest, limit, NOW);
    }

    private static DataType type(@Nullable Integer staleAfterHours) {
        return new DataType(
                "weight",
                "WeightRecord",
                "HKQuantityTypeIdentifierBodyMass",
                StoredAs.MEASUREMENT,
                Aggregation.LATEST,
                DefaultState.ENABLED,
                true,
                null,
                staleAfterHours,
                "kg",
                "weight",
                null);
    }

    private static ExternalRefRepository.TypeSourceRow row(
            String type, @Nullable String device, @Nullable String app, long epoch) {
        return new ExternalRefRepository.TypeSourceRow() {
            @Override
            public String getRecordType() {
                return type;
            }

            @Override
            public @Nullable String getDevice() {
                return device;
            }

            @Override
            public @Nullable String getApp() {
                return app;
            }

            @Override
            public Number getFirstEpochSeconds() {
                return epoch - 10;
            }

            @Override
            public Number getLastEpochSeconds() {
                return epoch;
            }
        };
    }
}
