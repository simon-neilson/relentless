package app.relentless.training;

import java.math.BigDecimal;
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

    /**
     * The activity word a Train session's entry carries. It's one of the starter type's other words,
     * and an entry from Train with no type of its own is the type everything so far is anyway.
     */
    // INTEGRATION(M12): every Train session gets a type from its template or a pick, and this word goes (slice 4).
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
     * @param activeKcal null when its type burns no energy (FR-TRN-41)
     * @param source {@code WATCH} when the kcal are the watch's, else an estimate; null with no kcal
     * @param basis how the coach arrived at its estimate, in a sentence; null for other sources
     * @param distanceKm the distance its sets recorded, or null (FR-TRN-40)
     */
    record SessionActivity(
            UUID sessionId,
            LocalDate occurredOn,
            Instant startedAt,
            int durationMinutes,
            String description,
            Integer activeKcal,
            KcalSource source,
            String basis,
            BigDecimal distanceKm) {}
}
