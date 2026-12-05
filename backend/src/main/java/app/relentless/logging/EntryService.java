package app.relentless.logging;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.EntriesApi.ChangeResult;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logs, changes, deletes and restores entries: food and drink, activity and measurements (FR-FOOD-06,
 * FR-ACT-02, FR-MEAS-02). Every change is one changeset that can be undone (FR-HIST-01).
 *
 * <p>This is the one way entries are written: the API, Claude's write tools, drafts, imports, device
 * sync (M5) and finished workouts (M7) all come through here. Each public method has a variant for
 * callers already inside a transaction bound to the user.
 *
 * <p>The work is split by the question each part answers: {@link EntryChanges} writes (with {@link
 * EntryCreation} and {@link EntryPatching}), {@link EntryReads} and {@link EntryDays} read, and
 * {@link EntryViews} shows.
 */
@Service
public class EntryService {

    static final String FOOD = "food_entry";
    public static final String ACTIVITY = "activity_entry";
    static final String MEASUREMENT = "measurement";

    /** The activity word of a device's day total, which is never a session. */
    public static final String DEVICE_DAY = "device_day";

    /** The name sensitive measurement values are encrypted under; see {@link FieldCipher}. */
    static final String VALUE_FIELD = "measurement.value";

    static final Pattern ACTIVITY_TYPE = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    static final long MAX_DAYS_AHEAD = 1;

    private final EntryChanges changes;
    private final EntryReads reads;
    private final EntryDays days;
    private final EntryViews views;
    private final RowLevelSecurity rowLevelSecurity;

    EntryService(
            EntryChanges changes,
            EntryReads reads,
            EntryDays days,
            EntryViews views,
            RowLevelSecurity rowLevelSecurity) {
        this.changes = changes;
        this.reads = reads;
        this.days = days;
        this.views = views;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    // --- Logging ---

    /** Saves entries as one changeset. A retry with the same idempotency key returns the first result. */
    @Transactional
    public ChangeResult log(UUID userId, EntriesApi.LogRequest request, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return changes.log(
                userId,
                request.entries(),
                meta.withDescription(request.description() == null ? meta.description() : request.description()),
                saved -> {});
    }

    /** {@link #log} for callers already in a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult logBound(UUID userId, List<EntryInput> inputs, ChangeMeta meta) {
        return changes.log(userId, inputs, meta, saved -> {});
    }

    /**
     * {@link #logBound(UUID, List, ChangeMeta)}, telling {@code onSaved} how many entries are stored
     * so far, for a long save the app follows (NFR-UX-11).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult logBound(UUID userId, List<EntryInput> inputs, ChangeMeta meta, IntConsumer onSaved) {
        return changes.log(userId, inputs, meta, onSaved);
    }

    // --- Changing ---

    @Transactional
    public ChangeResult update(UUID userId, UUID entryId, EntryPatch patch, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return changes.update(userId, Map.of(entryId, patch), meta);
    }

    /** Changes several entries as one changeset, for corrections in chat (FR-FOOD-06). */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult updateBound(UUID userId, Map<UUID, EntryPatch> patches, ChangeMeta meta) {
        return changes.update(userId, patches, meta);
    }

    /**
     * Soft-deletes one entry, if it's still at {@code expectedVersion} when that's given: one changed
     * on another device since is kept, with 409 {@code CHANGED_ELSEWHERE} (FR-SYNC-05).
     */
    @Transactional
    public ChangeResult delete(UUID userId, UUID entryId, @Nullable Long expectedVersion, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        changes.requireVersion(userId, entryId, expectedVersion);
        return changes.setDeleted(userId, List.of(entryId), meta, true);
    }

    /** Soft-deletes entries; they can be restored or the change undone (FR-HIST-02). */
    @Transactional
    public ChangeResult delete(UUID userId, List<UUID> entryIds, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return changes.setDeleted(userId, entryIds, meta, true);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult deleteBound(UUID userId, List<UUID> entryIds, ChangeMeta meta) {
        return changes.setDeleted(userId, entryIds, meta, true);
    }

    @Transactional
    public ChangeResult restore(UUID userId, UUID entryId, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return changes.setDeleted(userId, List.of(entryId), meta, false);
    }

    // --- Reading ---

    @Transactional
    public EntriesApi.EntriesResponse list(
            UUID userId, LocalDate from, LocalDate to, Set<EntryKind> kinds, boolean includeDeleted) {
        rowLevelSecurity.bindUser(userId);
        LocalDate last = to == null ? from : to;
        if (last.isBefore(from) || from.plusDays(366).isBefore(last)) {
            throw Problems.badRequest("A range runs forwards, for at most a year.");
        }
        return new EntriesApi.EntriesResponse(reads.entries(userId, from, last, kinds, includeDeleted));
    }

    @Transactional
    public Entry get(UUID userId, UUID entryId) {
        rowLevelSecurity.bindUser(userId);
        return reads.get(userId, entryId);
    }

    /** One entry, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry getBound(UUID userId, UUID entryId) {
        return reads.get(userId, entryId);
    }

    /**
     * Gives an activity entry its session type, as Train does with its session's (FR-TRN-39). Null
     * leaves it to be found from the entry's word. For callers bound to the user.
     */
    // INTEGRATION(M12): picking or changing an entry's type from Log keeps it in the history (slice 5).
    @Transactional(propagation = Propagation.MANDATORY)
    public void setSessionTypeBound(UUID userId, UUID entryId, UUID sessionTypeId) {
        reads.setSessionType(userId, entryId, sessionTypeId);
    }

    /** Entries dated in a range, in time order, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Entry> entriesBound(
            UUID userId, LocalDate from, LocalDate to, Set<EntryKind> kinds, boolean includeDeleted) {
        return reads.entries(userId, from, to, kinds, includeDeleted);
    }

    /**
     * What a day's status needs from its food and activity (SPEC §5.1): whether anything was logged,
     * and whether every food entry was reconstructed afterwards.
     */
    public record DayLog(boolean logged, boolean reconstructedOnly) {}

    /**
     * Each day in a range with live food or activity, as counts read in the database rather than the
     * entries themselves, for callers bound to the user. Days with neither are left out.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<LocalDate, DayLog> dayLogsBound(UUID userId, LocalDate from, LocalDate to) {
        return days.dayLogs(userId, from, to);
    }

    /** An activity's day, source, steps and active calories: what effective figures are made of. */
    public record ActivityFigures(
            UUID id, LocalDate occurredOn, EntrySource source, Integer steps, BigDecimal activeKcal) {}

    /**
     * {@link ActivityFigures} for each live activity in a range, for callers bound to the user. As
     * the day shows them: a session whose type burns no energy has no active calories.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<ActivityFigures> activityFiguresBound(UUID userId, LocalDate from, LocalDate to) {
        return days.activityFigures(userId, from, to);
    }

    /**
     * The live measurements of one type dated in a range, in time order, for callers bound to the
     * user. As {@link #entriesBound} with only that type, but it reads only that type's rows: a watch
     * can send other measurements by the thousand, and every row read is paid for in database
     * transfer.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Entry> measurementsBound(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        return reads.measurements(userId, typeKey, from, to);
    }

    /** {@link EntryReads#regularMeasurements}, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<RegularMeasurement> regularMeasurementsBound(UUID userId, LocalDate from, LocalDate to, int minTimes) {
        return reads.regularMeasurements(userId, from, to, minTimes);
    }

    /**
     * The day the user started using the app: when they first recorded an entry, of any kind and
     * deleted or not, on the day clock (SPEC §5.1). It goes by when the entry was made, not the day
     * it's for, so back-dated entries never move it earlier. Empty until they've recorded one. Gap
     * prompts only look at the days after it (FR-BACK-07).
     */
    @Transactional
    public Optional<LocalDate> firstUseDay(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return days.firstUseDay(userId);
    }

    /** {@link #firstUseDay}, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LocalDate> firstUseDayBound(UUID userId) {
        return days.firstUseDay(userId);
    }

    /** The day an entry made now belongs to, allowing for the cut-off hour (SPEC §5.1). */
    @Transactional(propagation = Propagation.MANDATORY)
    public LocalDate currentDay(UUID userId) {
        return days.currentDay(userId);
    }

    /** The first result of an earlier change made with this idempotency key, if there was one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ChangeResult> replayBound(UUID userId, String idempotencyKey) {
        return idempotencyKey == null
                ? Optional.empty()
                : views.replay(userId, ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey));
    }
}
