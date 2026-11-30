package app.relentless.training;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a finished session's calories go: an activity entry for the day, so it feeds the energy
 * balance straight away (FR-TRN-14).
 *
 * <p>{@link LoggedTrainingActivities} writes it through the entries service. Calls run inside a
 * transaction already bound to the user.
 */
public interface TrainingActivities {

    /** The activity type a gym session is logged as. */
    String GYM = "gym";

    /**
     * Records or replaces the activity entry for a session. Idempotent on {@code sessionId}.
     *
     * @return the activity entry's id, or empty if nothing was recorded
     */
    Optional<UUID> record(UUID userId, SessionActivity activity);

    /** Removes the session's activity entry, when a finished session is discarded. */
    void remove(UUID userId, UUID sessionId, UUID activityEntryId);

    /**
     * A session as an activity: type {@code gym}, with its duration and active kcal.
     *
     * @param source {@code WATCH} when the kcal are the watch's, else an estimate
     * @param basis how the coach arrived at its estimate, in a sentence; null for other sources
     */
    record SessionActivity(
            UUID sessionId,
            LocalDate occurredOn,
            Instant startedAt,
            int durationMinutes,
            String description,
            int activeKcal,
            KcalSource source,
            String basis) {}
}
