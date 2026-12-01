package app.relentless.training;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;

/**
 * A finished session as an activity entry of type {@code gym} (FR-TRN-14), so its calories feed
 * the energy balance straight away. Finishing again, or the watch's figures arriving, changes the
 * same entry; an entry the person deleted is logged afresh.
 *
 * <p>The entry's source is the workout, never the device, even with the watch's calories: the day's
 * device total already holds those, and the engine picks one source of active calories for a day.
 */
@Component
class LoggedTrainingActivities implements TrainingActivities {

    private final EntryService entries;
    private final WorkoutSessionRepository sessions;
    private final UserCalendar calendar;

    LoggedTrainingActivities(EntryService entries, WorkoutSessionRepository sessions, UserCalendar calendar) {
        this.entries = entries;
        this.sessions = sessions;
        this.calendar = calendar;
    }

    @Override
    public Optional<UUID> record(UUID userId, SessionActivity activity) {
        LocalTime time =
                activity.startedAt().atZone(calendar.zone(userId)).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        Provenance provenance = activity.source() == KcalSource.WATCH ? Provenance.PRECISE : Provenance.ESTIMATED;
        List<String> notes = List.of(note(activity.source(), activity.basis()));
        ActivityFields fields = new ActivityFields(
                GYM,
                BigDecimal.valueOf(activity.durationMinutes()),
                null,
                null,
                BigDecimal.valueOf(activity.activeKcal()),
                null);
        ChangeMeta meta = ChangeMeta.of(ChangeOrigin.WORKOUT).withDescription("Gym session: " + activity.description());
        Optional<UUID> existing = sessions.findByIdAndUserId(activity.sessionId(), userId)
                .map(WorkoutSession::getActivityEntryId)
                .filter(id -> live(userId, id));
        if (existing.isPresent()) {
            entries.updateBound(
                    userId,
                    Map.of(
                            existing.get(),
                            new EntryPatch(
                                    activity.occurredOn(),
                                    time,
                                    null,
                                    activity.description(),
                                    provenance,
                                    null,
                                    notes,
                                    null,
                                    fields,
                                    null)),
                    meta);
            return existing;
        }
        UUID created = entries.logBound(
                        userId,
                        List.of(new EntryInput(
                                EntryKind.ACTIVITY,
                                activity.occurredOn(),
                                time,
                                activity.description(),
                                provenance,
                                null,
                                notes,
                                null,
                                fields,
                                null)),
                        meta)
                .entries()
                .getFirst()
                .id();
        return Optional.of(created);
    }

    @Override
    public void remove(UUID userId, UUID sessionId, UUID activityEntryId) {
        if (activityEntryId != null && live(userId, activityEntryId)) {
            entries.deleteBound(
                    userId,
                    List.of(activityEntryId),
                    ChangeMeta.of(ChangeOrigin.WORKOUT).withDescription("Gym session discarded"));
        }
    }

    private boolean live(UUID userId, UUID entryId) {
        try {
            return !entries.getBound(userId, entryId).deleted();
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    private static String note(KcalSource source, String basis) {
        return switch (source) {
            case WATCH -> "The session's whole burn, as your devices measured it";
            case COACH ->
                basis == null || basis.isBlank()
                        ? "The session's whole burn, estimated by your coach from its sets"
                        : "The session's whole burn, estimated by your coach from its sets: " + basis.strip();
            case LEARNED -> "Active calories estimated from the session's length, at the rate your watch has shown";
            case DEFAULT -> "Active calories estimated from the session's length";
        };
    }
}
