package app.relentless.metrics;

import app.relentless.sync.Hub;
import app.relentless.sync.SyncApi.TypeHealth;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Request and response bodies for metric states (SPEC §4.28). */
public final class MetricStatesApi {

    private MetricStatesApi() {}

    /** A metric's state for a person (FR-MET-02). */
    public enum MetricAvailability {
        /** Data is arriving as usual: shown and used. */
        COMING_IN,
        /** It had data and stopped, or its read failed: shown with the (!) and used as missing. */
        LATE,
        /** Nothing feeds it: hidden and not used. */
        NO_SOURCE,
        /** The person chose to ignore it until newer data arrives: hidden until then. */
        IGNORED
    }

    /** Why a metric isn't coming in. */
    public enum MetricCause {
        /** It has never had data (or none in the last year). */
        NEVER,
        /** Its device types are switched off in Relentless. */
        SWITCHED_OFF,
        /** It stopped arriving from its device. */
        STOPPED,
        /** The phone that sends it hasn't synced lately. */
        PHONE_NOT_SYNCED,
        /** The phone's last read of its device type failed. */
        READ_FAILED,
        /** Health Connect doesn't let Relentless read its device type (on Android, where it can tell). */
        NOT_ALLOWED,
        /** The person usually logs it, and hasn't lately. */
        NOT_LOGGED,
        /** It was Late for too long, so it's treated as having no source. */
        GONE,
        /** Its group isn't part of how the person uses the app, such as food (FR-TRD-12). */
        NOT_IN_USE,
        /** A metric it's worked out from isn't coming in. */
        INPUTS,
        /** The person chose to ignore it until it's back. */
        IGNORED
    }

    /**
     * One device data type that feeds a metric, and where it stands (FR-DEV-07).
     *
     * @param key the device type's registry key
     * @param health its sync health on the person's current hub
     * @param ignored the person is ignoring it until newer data arrives
     * @param error the phone's code for its last read's failure, such as {@code not_permitted}
     */
    public record FeedingType(
            String key,
            TypeHealth health,
            boolean ignored,
            @Schema(nullable = true) String error) {

        /** The phone reported that Health Connect doesn't let it read this type. */
        public boolean notAllowed() {
            return health == TypeHealth.ERROR && NOT_PERMITTED.equals(error);
        }
    }

    /** The phone's code for a type Health Connect doesn't let it read. */
    static final String NOT_PERMITTED = "not_permitted";

    /**
     * A metric's state.
     *
     * @param metric the stats metric, such as {@code sleep.duration}
     * @param label its name, such as Sleep
     * @param state Coming in, Late, No source or Ignored
     * @param cause why it isn't coming in; null when it is
     * @param lastOn the last day it had data, within the last year
     * @param lateOn the day it was (or will be) Late from, by its rhythm; null for a metric that can't
     *     be Late
     * @param hiddenOn the day a Late metric stops being shown (FR-MET-02); null for one that can't be
     *     Late
     * @param types the device data types that feed it, with where each stands
     * @param logged whether the person's own logging can feed it, so Log it is a fix
     * @param inputs for a figure worked out from others, those that aren't coming in
     * @param from for a figure worked out from others, all of them, so a screen can say where it comes
     *     from
     * @param lastDevice the device its newest data came from, by its friendly name from {@code
     *     sync/source-names.yml}, else as the hub names it
     * @param lastApp the app its newest data came from, by its friendly name from {@code
     *     sync/source-names.yml}, else its package
     * @param key its place among the key metrics, if it's one (FR-MET-05)
     * @param notTracked the person marked it I don't track this
     * @param plausibleMin the lowest figure it can be (FR-MET-06)
     * @param plausibleMax the highest figure it can be
     * @param about a line on what usually records it
     */
    public record MetricStateView(
            String metric,
            String label,
            MetricAvailability state,
            @Schema(nullable = true) MetricCause cause,
            @Schema(nullable = true) LocalDate lastOn,
            @Schema(nullable = true) LocalDate lateOn,
            @Schema(nullable = true) LocalDate hiddenOn,
            List<FeedingType> types,
            boolean logged,
            List<String> inputs,
            List<String> from,
            @Schema(nullable = true) String lastDevice,
            @Schema(nullable = true) String lastApp,
            @Schema(nullable = true) Integer key,
            boolean notTracked,
            @Schema(nullable = true) Double plausibleMin,
            @Schema(nullable = true) Double plausibleMax,
            @Schema(nullable = true) String about) {

        public boolean shown() {
            return state == MetricAvailability.COMING_IN || state == MetricAvailability.LATE;
        }
    }

    /**
     * Several metrics' states.
     *
     * @param today the person's current day
     * @param hub the hub the person syncs from most recently
     * @param lastSyncedAt when that hub last synced; null if never
     */
    public record MetricStates(
            LocalDate today,
            Hub hub,
            @Schema(nullable = true) Instant lastSyncedAt,
            List<MetricStateView> states) {}

    /** Ignore a Late metric until newer data of it arrives (FR-MET-04). */
    public record IgnoreMetricRequest(@NotBlank String metric) {}

    /** Mark a key metric I don't track this, or put it back (FR-MET-05). */
    public record NotTrackedRequest(boolean notTracked) {}

    static @Nullable Double min(MetricSourceMap.Source source) {
        MetricSourceMap.Plausible plausible = source.plausible();
        return plausible == null ? null : plausible.min();
    }

    static @Nullable Double max(MetricSourceMap.Source source) {
        MetricSourceMap.Plausible plausible = source.plausible();
        return plausible == null ? null : plausible.max();
    }
}
