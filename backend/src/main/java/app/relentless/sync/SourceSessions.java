package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.training.TrainingWorkouts;
import app.relentless.user.ProfileService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sessions a connected source recorded (SPEC §4.21, FR-SRC-03, FR-SRC-04). Each keeps the source's
 * own id in {@code external_ref}, so syncing again never makes a duplicate, and a session that grew
 * since it was last read is updated. A session that overlaps one logged in Train joins it rather
 * than adding a second.
 *
 * <p>A source session holds only what the source recorded: its day, its start and its minutes. It
 * never carries a burn or steps, so the larger-figure rules for devices never meet it, and its
 * minutes are never active minutes: the source recorded the time, not movement. Nothing here makes
 * a session that wasn't recorded (FR-TRN-45).
 */
@Service
public class SourceSessions {

    /** The record type of a source's session, in {@code external_ref}. */
    static final String SESSION = "session";

    /** One session a source recorded, already mapped to the person's own session type. */
    public record SourceSession(String externalId, UUID sessionTypeId, String label, Instant start, Instant end) {}

    public record Result(int created, int updated, int unchanged, int joined, int skipped) {}

    private final ExternalRefRepository refs;
    private final EntryService entries;
    private final SessionRegistryService registries;
    private final TrainingWorkouts workouts;
    private final ProfileService profiles;

    SourceSessions(
            ExternalRefRepository refs,
            EntryService entries,
            SessionRegistryService registries,
            TrainingWorkouts workouts,
            ProfileService profiles) {
        this.refs = refs;
        this.entries = entries;
        this.registries = registries;
        this.workouts = workouts;
        this.profiles = profiles;
    }

    /** Saves a source's sessions; runs in the caller's transaction, bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Result save(UUID userId, String source, String sourceName, List<SourceSession> sessions) {
        ZoneId zone = ZoneId.of(profiles.get(userId).timezone());
        SessionRegistry registry = registries.registry(userId);
        int created = 0;
        int updated = 0;
        int unchanged = 0;
        int joined = 0;
        int skipped = 0;
        for (SourceSession session : sessions) {
            Optional<SessionRegistry.Type> type = registry.types().stream()
                    .filter(t -> session.sessionTypeId().equals(t.id()))
                    .filter(t -> !t.archived() && !t.category().archived())
                    .findFirst();
            long minutes = Duration.between(session.start(), session.end()).toMinutes();
            if (type.isEmpty() || minutes < 1) {
                // A type that's gone is never guessed at, and under a minute isn't a session.
                skipped++;
                continue;
            }
            String version = Long.toString(session.end().getEpochSecond());
            Optional<ExternalRef> existing =
                    refs.findByUserIdAndSourceAndExternalId(userId, source, session.externalId());
            if (existing.isPresent() && existing.get().getVersion().equals(version)) {
                unchanged++;
                continue;
            }
            ExternalRef ref = existing.orElseGet(() -> new ExternalRef(userId, source, SESSION, session.externalId()));
            if (existing.isPresent() && ref.getLink() == RefLink.OWN) {
                entries.updateBound(
                        userId,
                        Map.of(ref.getEntityId(), patch(type.get(), minutes)),
                        meta(sourceName, session, "Updated"));
                ref.point(
                        ACTIVITY, ref.getEntityId(), RefLink.OWN, version, session.start(), session.end(), null, null);
                updated++;
                continue;
            }
            Optional<LoggedWorkout> workout = existing.isPresent()
                    ? Optional.empty()
                    : workouts.overlapping(userId, session.start(), session.end()).stream()
                            .filter(w -> OverlapRules.sameSession(
                                    w.startedAt(), w.endedAt(), session.start(), session.end()))
                            .findFirst();
            if (existing.isPresent() || workout.isPresent()) {
                // It joins the Train session it overlaps, and adds no second session.
                UUID workoutId = workout.map(LoggedWorkout::id).orElse(ref.getEntityId());
                ref.point(WORKOUT, workoutId, RefLink.ATTACHED, version, session.start(), session.end(), null, null);
                refs.save(ref);
                joined++;
                continue;
            }
            LocalDate day = LocalDate.ofInstant(session.start(), zone);
            LocalTime time = LocalTime.ofInstant(session.start().truncatedTo(ChronoUnit.MINUTES), zone);
            var result = entries.logBound(
                    userId,
                    List.of(new EntriesApi.EntryInput(
                            EntryKind.ACTIVITY,
                            day,
                            time,
                            type.get().name(),
                            null,
                            null,
                            null,
                            null,
                            fields(type.get(), minutes),
                            null)),
                    meta(sourceName, session, "Recorded"));
            ref.point(
                    ACTIVITY,
                    result.entries().getFirst().id(),
                    RefLink.OWN,
                    version,
                    session.start(),
                    session.end(),
                    null,
                    null);
            refs.save(ref);
            created++;
        }
        return new Result(created, updated, unchanged, joined, skipped);
    }

    private static final String ACTIVITY = SyncIngestService.ACTIVITY_ENTRY;
    private static final String WORKOUT = SyncIngestService.WORKOUT;

    private static EntriesApi.ActivityFields fields(SessionRegistry.Type type, long minutes) {
        return new EntriesApi.ActivityFields(
                type.key(), BigDecimal.valueOf(minutes), null, null, null, null, type.id());
    }

    private static EntriesApi.EntryPatch patch(SessionRegistry.Type type, long minutes) {
        return new EntriesApi.EntryPatch(null, null, null, null, null, null, null, null, fields(type, minutes), null);
    }

    private static ChangeMeta meta(String sourceName, SourceSession session, String verb) {
        return new ChangeMeta(ChangeOrigin.SOURCE, verb + " from " + sourceName, null, null, session.label(), null);
    }
}
