package app.relentless.logging;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.ChangeResult;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Logs, changes, deletes and restores entries: food and drink, activity and measurements (FR-FOOD-06,
 * FR-ACT-02, FR-MEAS-02). Every change is one changeset that can be undone (FR-HIST-01).
 *
 * <p>This is the one way entries are written: the API, Claude's write tools, drafts, imports, device
 * sync (M5) and finished workouts (M7) all come through here. Each public method has a variant for
 * callers already inside a transaction bound to the user.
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

    private static final Pattern ACTIVITY_TYPE = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final long MAX_DAYS_AHEAD = 1;

    private final FoodEntryRepository foods;
    private final ActivityEntryRepository activities;
    private final MeasurementRepository measurements;
    private final MeasurementTypeRepository typeRepository;
    private final OverrideRepository overrideRepository;
    private final MeasurementTypeService types;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final AppUserRepository users;
    private final SettingsService settings;
    private final ConsentService consents;
    private final FieldCipher cipher;
    private final AuditService audit;
    private final JsonMapper json;
    private final Clock clock;
    private final SessionRegistryService sessionTypes;

    EntryService(
            FoodEntryRepository foods,
            ActivityEntryRepository activities,
            MeasurementRepository measurements,
            MeasurementTypeRepository typeRepository,
            OverrideRepository overrideRepository,
            MeasurementTypeService types,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            AppUserRepository users,
            SettingsService settings,
            ConsentService consents,
            FieldCipher cipher,
            AuditService audit,
            JsonMapper json,
            Clock clock,
            SessionRegistryService sessionTypes) {
        this.foods = foods;
        this.activities = activities;
        this.measurements = measurements;
        this.typeRepository = typeRepository;
        this.overrideRepository = overrideRepository;
        this.types = types;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.users = users;
        this.settings = settings;
        this.consents = consents;
        this.cipher = cipher;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
        this.sessionTypes = sessionTypes;
    }

    // --- Logging ---

    /** Saves entries as one changeset. A retry with the same idempotency key returns the first result. */
    @Transactional
    public ChangeResult log(UUID userId, EntriesApi.LogRequest request, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return logBound(
                userId,
                request.entries(),
                meta.withDescription(request.description() == null ? meta.description() : request.description()));
    }

    /** {@link #log} for callers already in a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult logBound(UUID userId, List<EntryInput> inputs, ChangeMeta meta) {
        return logBound(userId, inputs, meta, saved -> {});
    }

    /**
     * {@link #logBound(UUID, List, ChangeMeta)}, telling {@code onSaved} how many entries are stored
     * so far, for a long save the app follows (NFR-UX-11).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult logBound(UUID userId, List<EntryInput> inputs, ChangeMeta meta, IntConsumer onSaved) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (inputs.isEmpty()) {
            throw Problems.badRequest("Nothing to log.");
        }
        Context context = context(userId);
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<Stored> saved = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            saved.add(create(context, inputs.get(i), meta, i + 1));
            onSaved.accept(i + 1);
        }
        for (Stored stored : saved) {
            changesets.record(changeset, stored.type(), stored.id(), null, stored.state());
        }
        if (meta.description() == null) {
            changesets.describe(changeset, "Logged " + names(saved));
        }
        return result(context, changeset.getId(), saved);
    }

    // --- Changing ---

    @Transactional
    public ChangeResult update(UUID userId, UUID entryId, EntryPatch patch, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return updateBound(userId, Map.of(entryId, patch), meta);
    }

    /** Changes several entries as one changeset, for corrections in chat (FR-FOOD-06). */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult updateBound(UUID userId, Map<UUID, EntryPatch> patches, ChangeMeta meta) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        Context context = context(userId);
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<Stored> changed = new ArrayList<>();
        for (Map.Entry<UUID, EntryPatch> e : patches.entrySet()) {
            Loaded loaded = load(userId, e.getKey());
            if (loaded.deleted()) {
                throw Problems.conflict("That entry has been deleted. Restore it first.");
            }
            JsonNode before = loaded.state();
            Stored after = applyPatch(context, loaded, e.getValue());
            changesets.record(changeset, loaded.type(), loaded.id(), before, after.state());
            changed.add(after);
        }
        if (meta.description() == null) {
            changesets.describe(changeset, "Changed " + names(changed));
        }
        return result(context, changeset.getId(), changed);
    }

    /** Soft-deletes entries; they can be restored or the change undone (FR-HIST-02). */
    @Transactional
    public ChangeResult delete(UUID userId, List<UUID> entryIds, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return deleteBound(userId, entryIds, meta);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ChangeResult deleteBound(UUID userId, List<UUID> entryIds, ChangeMeta meta) {
        return setDeleted(userId, entryIds, meta, true);
    }

    @Transactional
    public ChangeResult restore(UUID userId, UUID entryId, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return setDeleted(userId, List.of(entryId), meta, false);
    }

    private ChangeResult setDeleted(UUID userId, List<UUID> entryIds, ChangeMeta meta, boolean delete) {
        requireHealthDataConsent(userId);
        Optional<ChangeResult> replay = replay(userId, meta);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (entryIds.isEmpty()) {
            throw Problems.badRequest("Name the entries.");
        }
        Context context = context(userId);
        List<Loaded> loaded =
                entryIds.stream().distinct().map(id -> load(userId, id)).toList();
        List<Loaded> toChange =
                loaded.stream().filter(l -> l.deleted() != delete).toList();
        if (toChange.isEmpty()) {
            return result(
                    context,
                    null,
                    loaded.stream().map(l -> current(userId, l.id())).toList());
        }
        Changeset changeset = changesets.open(
                userId, meta.origin(), meta.description(), meta.idempotencyKey(), meta.conversationId());
        List<Stored> changed = new ArrayList<>();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        for (Loaded l : toChange) {
            switch (l.type()) {
                case FOOD ->
                    foods.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                        if (delete) {
                            e.markDeleted(now);
                        } else {
                            e.restore();
                        }
                    });
                case ACTIVITY ->
                    activities.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                        if (delete) {
                            e.markDeleted(now);
                        } else {
                            e.restore();
                        }
                    });
                default ->
                    measurements.findByIdAndUserId(l.id(), userId).ifPresent(e -> {
                        if (delete) {
                            e.markDeleted(now);
                        } else {
                            e.restore();
                        }
                    });
            }
            Stored after = current(userId, l.id());
            changesets.record(changeset, l.type(), l.id(), l.state(), after.state());
            changed.add(after);
        }
        if (meta.description() == null) {
            changesets.describe(changeset, (delete ? "Deleted " : "Restored ") + names(changed));
        }
        return result(context, changeset.getId(), changed);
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
        return new EntriesApi.EntriesResponse(entriesBound(userId, from, last, kinds, includeDeleted));
    }

    @Transactional
    public Entry get(UUID userId, UUID entryId) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        Stored stored = current(userId, load(userId, entryId).id());
        return view(context, stored, new boolean[1]);
    }

    /** One entry, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry getBound(UUID userId, UUID entryId) {
        Context context = context(userId);
        return view(context, current(userId, load(userId, entryId).id()), new boolean[1]);
    }

    /**
     * Gives an activity entry its session type, as Train does with its session's (FR-TRN-39). Null
     * leaves it to be found from the entry's word. For callers bound to the user.
     */
    // INTEGRATION(M12): picking or changing an entry's type from Log keeps it in the history (slice 5).
    @Transactional(propagation = Propagation.MANDATORY)
    public void setSessionTypeBound(UUID userId, UUID entryId, UUID sessionTypeId) {
        // Loaded and set, so a later save of the same entry keeps it.
        activities.findByUserIdAndIdIn(userId, List.of(entryId)).forEach(e -> e.sessionTypeId(sessionTypeId));
    }

    /** A session type the person picked: one of their live types, or a problem. Null for none. */
    private static UUID sessionType(Context context, UUID typeId, String where) {
        if (typeId == null) {
            return null;
        }
        boolean live = context.sessions().types().stream()
                .anyMatch(t ->
                        typeId.equals(t.id()) && !t.archived() && !t.category().archived());
        if (!live) {
            throw Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, where + "that session type isn't one of yours.");
        }
        return typeId;
    }

    /** Entries dated in a range, in time order, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Entry> entriesBound(
            UUID userId, LocalDate from, LocalDate to, Set<EntryKind> kinds, boolean includeDeleted) {
        Context context = context(userId);
        Set<EntryKind> wanted = kinds == null || kinds.isEmpty() ? EnumSet.allOf(EntryKind.class) : kinds;
        List<Stored> found = new ArrayList<>();
        if (wanted.contains(EntryKind.FOOD)) {
            foods.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(stored(e)));
        }
        if (wanted.contains(EntryKind.ACTIVITY)) {
            activities.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(stored(e)));
        }
        if (wanted.contains(EntryKind.MEASUREMENT)) {
            measurements.findInRange(userId, from, to, includeDeleted).forEach(e -> found.add(stored(e)));
        }
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries = found.stream()
                .map(s -> view(context, s, sensitiveRead))
                .sorted(Comparator.comparing(Entry::occurredOn)
                        .thenComparing(Entry::time, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Entry::createdAt))
                .toList();
        if (sensitiveRead[0]) {
            audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_MEASUREMENT_READ, "measurement", null);
        }
        return entries;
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
        Map<LocalDate, DayLog> logs = new HashMap<>();
        for (Object[] row : foods.countsByDay(userId, from, to, Provenance.RECONSTRUCTED)) {
            long count = ((Number) row[1]).longValue();
            long reconstructed = row[2] == null ? 0 : ((Number) row[2]).longValue();
            logs.put((LocalDate) row[0], new DayLog(count > 0, count > 0 && reconstructed == count));
        }
        for (LocalDate day : activities.daysWithEntries(userId, from, to)) {
            logs.putIfAbsent(day, new DayLog(true, false));
        }
        return logs;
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
        List<Object[]> rows = activities.figuresInRange(userId, from, to);
        if (rows.isEmpty()) {
            return List.of();
        }
        SessionRegistry registry = sessionTypes.registry(userId);
        return rows.stream()
                .map(row -> {
                    EntrySource source = (EntrySource) row[2];
                    String type = (String) row[6];
                    boolean burns = DEVICE_DAY.equals(type)
                            || registry.resolve((UUID) row[5], type, source.isDevice(), source == EntrySource.WORKOUT)
                                    .map(SessionRegistry.Type::burns)
                                    .orElse(true);
                    return new ActivityFigures(
                            (UUID) row[0],
                            (LocalDate) row[1],
                            source,
                            (Integer) row[3],
                            burns ? (BigDecimal) row[4] : null);
                })
                .toList();
    }

    /**
     * The live measurements of one type dated in a range, in time order, for callers bound to the
     * user. As {@link #entriesBound} with only that type, but it reads only that type's rows: a watch
     * can send other measurements by the thousand, and every row read is paid for in database
     * transfer.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Entry> measurementsBound(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        Optional<MeasurementType> type = typeRepository.findByUserIdAndKey(userId, typeKey);
        if (type.isEmpty()) {
            return List.of();
        }
        Context context = context(userId);
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries = measurements.findOfTypeInRange(userId, type.get().getId(), from, to).stream()
                .map(e -> view(context, stored(e), sensitiveRead))
                .sorted(Comparator.comparing(Entry::occurredOn)
                        .thenComparing(Entry::time, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Entry::createdAt))
                .toList();
        if (sensitiveRead[0]) {
            audit.record(userId, AuditActor.USER, AuditAction.SENSITIVE_MEASUREMENT_READ, "measurement", null);
        }
        return entries;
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
        return firstUseDayBound(userId);
    }

    /** {@link #firstUseDay}, for callers bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LocalDate> firstUseDayBound(UUID userId) {
        Optional<Instant> first = Stream.of(
                        foods.firstCreatedAt(userId),
                        activities.firstCreatedAt(userId),
                        measurements.firstCreatedAt(userId))
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder());
        if (first.isEmpty()) {
            return Optional.empty();
        }
        Context context = context(userId);
        return Optional.of(DayClock.currentDay(first.get(), context.zone(), context.cutoffHour()));
    }

    /** The day an entry made now belongs to, allowing for the cut-off hour (SPEC §5.1). */
    @Transactional(propagation = Propagation.MANDATORY)
    public LocalDate currentDay(UUID userId) {
        Context context = context(userId);
        return DayClock.currentDay(clock.instant(), context.zone(), context.cutoffHour());
    }

    // --- Creating ---

    private Stored create(Context context, EntryInput input, ChangeMeta meta, int position) {
        String where = "Entry " + position + ": ";
        LocalDate day = input.occurredOn() == null ? context.today() : input.occurredOn();
        checkDate(context, day, where);
        Instant at = DayClock.at(day, input.time(), context.zone());
        EntrySource source = meta.source();
        List<String> assumptions = input.assumptions() == null ? List.of() : input.assumptions();
        UUID id = UUID.randomUUID();
        UUID userId = context.userId();
        return switch (input.kind()) {
            case FOOD -> {
                FoodFields f = input.food();
                if (f == null || f.kcal() == null) {
                    throw Problems.badRequest(where + "food needs kcal.");
                }
                String description = required(input.description(), where);
                Provenance provenance = provenance(input.provenance(), source);
                MealSlot slot = f.mealSlot() != null
                        ? f.mealSlot()
                        : DayClock.mealSlotAt(input.time() != null ? input.time() : context.localNow());
                FoodEntry entry = foods.save(new FoodEntry(
                        id,
                        userId,
                        new FoodEntry.State(
                                day,
                                at,
                                slot,
                                description,
                                f.quantity(),
                                blankToNull(f.unit()),
                                f.kcal(),
                                f.proteinG(),
                                f.carbsG(),
                                f.fatG(),
                                f.sugarG(),
                                f.fibreG(),
                                f.alcoholStd(),
                                f.foodItemId(),
                                source,
                                provenance,
                                confidence(input.confidence(), provenance),
                                assumptions,
                                meta.conversationId(),
                                null)));
                yield stored(entry);
            }
            case ACTIVITY -> {
                ActivityFields a = input.activity();
                if (a == null
                        || a.type() == null
                        || !ACTIVITY_TYPE.matcher(a.type()).matches()) {
                    throw Problems.badRequest(where + "activity needs a type of lower case letters and underscores.");
                }
                String description = required(input.description(), where);
                Provenance provenance = provenance(input.provenance(), source);
                UUID typeId = sessionType(context, a.sessionTypeId(), where);
                ActivityEntry entry = new ActivityEntry(
                        id,
                        userId,
                        new ActivityEntry.State(
                                day,
                                at,
                                a.type(),
                                description,
                                a.durationMin(),
                                a.steps(),
                                a.distanceKm(),
                                a.activeKcal(),
                                a.activityItemId(),
                                source,
                                meta.sourceApp(),
                                meta.sourceDevice(),
                                provenance,
                                confidence(input.confidence(), provenance),
                                assumptions,
                                meta.conversationId(),
                                null));
                entry.sessionTypeId(typeId);
                yield stored(activities.save(entry));
            }
            case MEASUREMENT -> {
                MeasurementFields m = input.measurement();
                if (m == null || m.typeKey() == null) {
                    throw Problems.badRequest(where + "a measurement needs a typeKey.");
                }
                if (input.provenance() != null && input.provenance() != Provenance.PRECISE) {
                    throw Problems.badRequest(where + "measurements are never estimated.");
                }
                MeasurementType type = types.findByKey(userId, m.typeKey())
                        .filter(t -> t.getArchivedAt() == null)
                        .orElseThrow(() -> Problems.badRequest(where + "no such measurement type."));
                Value value = value(type, m, where);
                Measurement entry = measurements.save(new Measurement(
                        id, userId, storedValue(userId, type, value, day, at, blankToNull(m.note()), source, meta)));
                yield stored(entry);
            }
        };
    }

    private Measurement.State storedValue(
            UUID userId,
            MeasurementType type,
            Value value,
            LocalDate day,
            Instant at,
            String note,
            EntrySource source,
            ChangeMeta meta) {
        if (type.isSensitive()) {
            String plain = json.writeValueAsString(value);
            return new Measurement.State(
                    type.getId(),
                    type.getDefinitionVersion(),
                    day,
                    at,
                    null,
                    null,
                    cipher.encrypt(userId, VALUE_FIELD, plain),
                    true,
                    note,
                    source,
                    meta.sourceApp(),
                    meta.sourceDevice(),
                    meta.conversationId(),
                    null,
                    null,
                    null);
        }
        return new Measurement.State(
                type.getId(),
                type.getDefinitionVersion(),
                day,
                at,
                value.value(),
                value.value2(),
                value.text(),
                false,
                note,
                source,
                meta.sourceApp(),
                meta.sourceDevice(),
                meta.conversationId(),
                null,
                value.entered(),
                value.enteredUnit());
    }

    /**
     * A measurement's value in the type's own unit, and the figure as typed when it was typed in
     * another, such as a weigh-in in lb (FR-MEAS-02). Older values have no typed figure.
     */
    record Value(BigDecimal value, BigDecimal value2, String text, BigDecimal entered, String enteredUnit) {

        Value(BigDecimal value, BigDecimal value2, String text) {
            this(value, value2, text, null, null);
        }
    }

    private Value value(MeasurementType type, MeasurementFields m, String where) {
        String unit = m.unit() == null || m.unit().isBlank() ? type.getUnit() : m.unit();
        boolean ownUnit = UnitConversion.normalise(unit).equals(UnitConversion.normalise(type.getUnit()));
        if (!ownUnit && !types.accepts(type).contains(UnitConversion.normalise(unit))) {
            throw Problems.badRequest(where + type.getLabel() + " is recorded in " + type.getUnit() + ".");
        }
        return switch (type.getValueKind()) {
            case NUMBER -> {
                if (m.value() == null) {
                    throw Problems.badRequest(where + type.getLabel() + " needs a value.");
                }
                yield new Value(
                        UnitConversion.convert(m.value(), unit, type.getUnit()),
                        null,
                        null,
                        ownUnit ? null : m.value(),
                        ownUnit ? null : UnitConversion.normalise(unit));
            }
            case PAIR -> {
                if (m.value() == null || m.value2() == null) {
                    throw Problems.badRequest(where + type.getLabel() + " needs two values.");
                }
                yield new Value(
                        UnitConversion.convert(m.value(), unit, type.getUnit()),
                        UnitConversion.convert(m.value2(), unit, type.getUnit()),
                        null);
            }
            case TEXT -> {
                if (m.text() == null || m.text().isBlank()) {
                    throw Problems.badRequest(where + type.getLabel() + " needs text.");
                }
                yield new Value(null, null, m.text().strip());
            }
        };
    }

    // --- Patching ---

    private Stored applyPatch(Context context, Loaded loaded, EntryPatch patch) {
        if (patch.occurredOn() != null) {
            checkDate(context, patch.occurredOn(), "");
        }
        return switch (loaded.type()) {
            case FOOD -> patchFood(context, loaded, patch);
            case ACTIVITY -> patchActivity(context, loaded, patch);
            default -> patchMeasurement(context, loaded, patch);
        };
    }

    private Stored patchFood(Context context, Loaded loaded, EntryPatch patch) {
        FoodEntry entry = foods.findByIdAndUserId(loaded.id(), context.userId()).orElseThrow();
        FoodEntry.State s = entry.state();
        FoodFields f = patch.food() == null ? emptyFood() : patch.food();
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Provenance provenance = or(patch.provenance(), s.provenance());
        entry.apply(new FoodEntry.State(
                day,
                time(context, patch, s.occurredAt(), s.occurredOn(), day),
                or(f.mealSlot(), s.mealSlot()),
                or(patch.description(), s.description()),
                or(f.quantity(), s.quantity()),
                or(blankToNull(f.unit()), s.unit()),
                or(f.kcal(), s.kcal()),
                or(f.proteinG(), s.proteinG()),
                or(f.carbsG(), s.carbsG()),
                or(f.fatG(), s.fatG()),
                or(f.sugarG(), s.sugarG()),
                or(f.fibreG(), s.fibreG()),
                or(f.alcoholStd(), s.alcoholStd()),
                or(f.foodItemId(), s.foodItemId()),
                s.source(),
                provenance,
                patchedConfidence(patch, provenance, s.confidence()),
                or(patch.assumptions(), s.assumptions()),
                s.conversationId(),
                null));
        return stored(entry);
    }

    private Stored patchActivity(Context context, Loaded loaded, EntryPatch patch) {
        ActivityEntry entry =
                activities.findByIdAndUserId(loaded.id(), context.userId()).orElseThrow();
        ActivityEntry.State s = entry.state();
        ActivityFields a = patch.activity() == null ? emptyActivity() : patch.activity();
        if (a.type() != null && !ACTIVITY_TYPE.matcher(a.type()).matches()) {
            throw Problems.badRequest("An activity type is lower case letters and underscores.");
        }
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Provenance provenance = or(patch.provenance(), s.provenance());
        entry.apply(new ActivityEntry.State(
                day,
                time(context, patch, s.occurredAt(), s.occurredOn(), day),
                or(a.type(), s.type()),
                or(patch.description(), s.description()),
                or(a.durationMin(), s.durationMin()),
                or(a.steps(), s.steps()),
                or(a.distanceKm(), s.distanceKm()),
                or(a.activeKcal(), s.activeKcal()),
                or(a.activityItemId(), s.activityItemId()),
                s.source(),
                s.sourceApp(),
                s.sourceDevice(),
                provenance,
                patchedConfidence(patch, provenance, s.confidence()),
                or(patch.assumptions(), s.assumptions()),
                s.conversationId(),
                null));
        return stored(entry);
    }

    /** The patch's confidence, else the provenance's default when the provenance changed, else the old one. */
    private static BigDecimal patchedConfidence(EntryPatch patch, Provenance provenance, BigDecimal old) {
        if (patch.confidence() != null) {
            return patch.confidence();
        }
        return patch.provenance() != null ? confidence(null, provenance) : old;
    }

    private Stored patchMeasurement(Context context, Loaded loaded, EntryPatch patch) {
        UUID userId = context.userId();
        Measurement entry = measurements.findByIdAndUserId(loaded.id(), userId).orElseThrow();
        Measurement.State s = entry.state();
        MeasurementFields m = patch.measurement();
        if (patch.provenance() != null && patch.provenance() != Provenance.PRECISE) {
            throw Problems.badRequest("Measurements are never estimated.");
        }
        MeasurementType type = patchedType(userId, s, m);
        LocalDate day = or(patch.occurredOn(), s.occurredOn());
        Instant at = time(context, patch, s.occurredAt(), s.occurredOn(), day);
        boolean newValue = m != null && (m.value() != null || m.value2() != null || m.text() != null);
        boolean typeChanged = !type.getId().equals(s.typeId());
        String note = m != null && m.note() != null ? blankToNull(m.note()) : s.note();
        entry.apply(
                newValue || typeChanged
                        ? correctedValue(userId, s, m, type, typeChanged, day, at, note)
                        : new Measurement.State(
                                s.typeId(),
                                s.definitionVersion(),
                                day,
                                at,
                                s.valueNum(),
                                s.valueNum2(),
                                s.valueText(),
                                s.valueEncrypted(),
                                note,
                                s.source(),
                                s.sourceApp(),
                                s.sourceDevice(),
                                s.conversationId(),
                                null,
                                s.enteredNum(),
                                s.enteredUnit()));
        return stored(entry);
    }

    /** The reading's type, or the one the patch moves it to. */
    private MeasurementType patchedType(UUID userId, Measurement.State s, MeasurementFields m) {
        MeasurementType type =
                typeRepository.findByIdAndUserId(s.typeId(), userId).orElseThrow();
        if (m != null && m.typeKey() != null && !m.typeKey().equals(type.getKey())) {
            return types.findByKey(userId, m.typeKey())
                    .filter(t -> t.getArchivedAt() == null)
                    .orElseThrow(() -> Problems.badRequest("No such measurement type."));
        }
        return type;
    }

    /** A new value or type: the reading stored again, merged with what the patch leaves out. */
    private Measurement.State correctedValue(
            UUID userId,
            Measurement.State s,
            MeasurementFields m,
            MeasurementType type,
            boolean typeChanged,
            LocalDate day,
            Instant at,
            String note) {
        Value old = plainValue(userId, s);
        MeasurementFields merged = new MeasurementFields(
                type.getKey(),
                m != null && m.value() != null ? m.value() : old.value(),
                m != null && m.value2() != null ? m.value2() : old.value2(),
                m != null && m.text() != null ? m.text() : old.text(),
                m != null && m.value() != null ? m.unit() : type.getUnit(),
                null);
        Measurement.State fresh = storedValue(
                userId,
                type,
                value(type, merged, ""),
                day,
                at,
                note,
                s.source(),
                new ChangeMeta(ChangeOrigin.FORM, null, null, s.conversationId(), s.sourceApp(), s.sourceDevice()));
        // A corrected value keeps the definition it was taken under, unless the type changed.
        return new Measurement.State(
                fresh.typeId(),
                typeChanged ? fresh.definitionVersion() : s.definitionVersion(),
                fresh.occurredOn(),
                fresh.occurredAt(),
                fresh.valueNum(),
                fresh.valueNum2(),
                fresh.valueText(),
                fresh.valueEncrypted(),
                fresh.note(),
                fresh.source(),
                fresh.sourceApp(),
                fresh.sourceDevice(),
                fresh.conversationId(),
                null,
                fresh.enteredNum(),
                fresh.enteredUnit());
    }

    /** The new moment: a new time, the old time moved to a new day, or cleared. */
    private static Instant time(Context context, EntryPatch patch, Instant old, LocalDate oldDay, LocalDate day) {
        if (Boolean.TRUE.equals(patch.clearTime())) {
            return null;
        }
        if (patch.time() != null) {
            return DayClock.at(day, patch.time(), context.zone());
        }
        if (old != null && !day.equals(oldDay)) {
            return DayClock.at(day, DayClock.localTime(old, context.zone()), context.zone());
        }
        return old;
    }

    // --- Loading and views ---

    /** One stored entry: its type, id and state as the history keeps it. */
    record Stored(String type, UUID id, JsonNode state, Object entity) {}

    record Loaded(String type, UUID id, JsonNode state, boolean deleted) {}

    private Stored stored(FoodEntry e) {
        return new Stored(FOOD, e.getId(), json.valueToTree(e.state()), e);
    }

    private Stored stored(ActivityEntry e) {
        return new Stored(ACTIVITY, e.getId(), json.valueToTree(e.state()), e);
    }

    private Stored stored(Measurement e) {
        return new Stored(MEASUREMENT, e.getId(), json.valueToTree(e.state()), e);
    }

    private Loaded load(UUID userId, UUID id) {
        Optional<FoodEntry> food = foods.findByIdAndUserId(id, userId);
        if (food.isPresent()) {
            return new Loaded(
                    FOOD, id, json.valueToTree(food.get().state()), food.get().isDeleted());
        }
        Optional<ActivityEntry> activity = activities.findByIdAndUserId(id, userId);
        if (activity.isPresent()) {
            return new Loaded(
                    ACTIVITY,
                    id,
                    json.valueToTree(activity.get().state()),
                    activity.get().isDeleted());
        }
        Measurement m =
                measurements.findByIdAndUserId(id, userId).orElseThrow(() -> Problems.notFound("No such entry"));
        return new Loaded(MEASUREMENT, id, json.valueToTree(m.state()), m.isDeleted());
    }

    private Stored current(UUID userId, UUID id) {
        return foods.findByIdAndUserId(id, userId)
                .map(this::stored)
                .or(() -> activities.findByIdAndUserId(id, userId).map(this::stored))
                .or(() -> measurements.findByIdAndUserId(id, userId).map(this::stored))
                .orElseThrow(() -> Problems.notFound("No such entry"));
    }

    /** The first result of an earlier change made with this idempotency key, if there was one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ChangeResult> replayBound(UUID userId, String idempotencyKey) {
        return idempotencyKey == null
                ? Optional.empty()
                : replay(userId, ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey));
    }

    private Optional<ChangeResult> replay(UUID userId, ChangeMeta meta) {
        return changesets.findByIdempotencyKey(userId, meta.idempotencyKey()).map(existing -> {
            Context context = context(userId);
            List<Stored> touched = changesets.entityIds(userId, existing.getId()).stream()
                    .map(id -> current(userId, id))
                    .toList();
            return result(context, existing.getId(), touched);
        });
    }

    private ChangeResult result(Context context, UUID changesetId, List<Stored> stored) {
        boolean[] sensitiveRead = new boolean[1];
        List<Entry> entries =
                stored.stream().map(s -> view(context, s, sensitiveRead)).toList();
        int undoSeconds = settings.value(context.userId(), "undo.seconds").asInt();
        return new ChangeResult(changesetId, entries, undoSeconds);
    }

    private Entry view(Context context, Stored stored, boolean[] sensitiveRead) {
        ZoneId zone = context.zone();
        return switch (stored.entity()) {
            case FoodEntry e -> {
                FoodEntry.State s = e.state();
                yield new Entry(
                        e.getId(),
                        EntryKind.FOOD,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        s.description(),
                        s.source(),
                        s.provenance(),
                        s.confidence(),
                        s.assumptions(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        new FoodFields(
                                s.mealSlot(),
                                s.quantity(),
                                s.unit(),
                                s.kcal(),
                                s.proteinG(),
                                s.carbsG(),
                                s.fatG(),
                                s.sugarG(),
                                s.fibreG(),
                                s.alcoholStd(),
                                s.foodItemId()),
                        null,
                        null);
            }
            case ActivityEntry e -> {
                ActivityEntry.State s = e.state();
                yield new Entry(
                        e.getId(),
                        EntryKind.ACTIVITY,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        s.description(),
                        s.source(),
                        s.provenance(),
                        s.confidence(),
                        s.assumptions(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        null,
                        activityView(context, e, s),
                        null);
            }
            case Measurement e -> {
                Measurement.State s = e.state();
                MeasurementType type = context.type(s.typeId());
                if (s.valueEncrypted()) {
                    sensitiveRead[0] = true;
                }
                Value v = plainValue(context.userId(), s);
                yield new Entry(
                        e.getId(),
                        EntryKind.MEASUREMENT,
                        s.occurredOn(),
                        DayClock.localTime(s.occurredAt(), zone),
                        type.getLabel(),
                        s.source(),
                        null,
                        null,
                        List.of(),
                        s.deletedAt() != null,
                        context.excluded(e.getId()),
                        createdAt(e.getCreatedAt()),
                        null,
                        null,
                        new EntriesApi.MeasurementView(
                                type.getKey(),
                                type.getLabel(),
                                type.getUnit(),
                                type.getValueKind(),
                                Numbers.plain(v.value()),
                                Numbers.plain(v.value2()),
                                v.text(),
                                s.note(),
                                s.definitionVersion(),
                                Numbers.plain(v.entered()),
                                v.enteredUnit()));
            }
            default -> throw new IllegalStateException();
        };
    }

    private Instant createdAt(Instant created) {
        return created == null ? clock.instant() : created;
    }

    /** A measurement's value in the clear. */
    Value plainValue(UUID userId, Measurement.State s) {
        if (!s.valueEncrypted()) {
            return new Value(s.valueNum(), s.valueNum2(), s.valueText(), s.enteredNum(), s.enteredUnit());
        }
        return json.readValue(cipher.decrypt(userId, VALUE_FIELD, s.valueText()), Value.class);
    }

    // --- Context and defaults ---

    /**
     * An activity as the day shows it, with its session's category and type (FR-TRN-41). A session
     * whose type burns no energy shows no calories, whatever the entry holds, so turning the switch
     * back brings them back.
     */
    private static EntriesApi.ActivityView activityView(Context context, ActivityEntry e, ActivityEntry.State s) {
        Optional<SessionRegistry.Type> type = DEVICE_DAY.equals(s.type())
                ? Optional.empty()
                : context.sessions()
                        .resolve(e.sessionTypeId(), s.type(), s.source().isDevice(), s.source() == EntrySource.WORKOUT);
        boolean burns = type.map(SessionRegistry.Type::burns).orElse(true);
        return new EntriesApi.ActivityView(
                s.type(),
                s.durationMin(),
                s.steps(),
                s.distanceKm(),
                burns ? s.activeKcal() : null,
                s.activityItemId(),
                s.sourceApp(),
                s.sourceDevice(),
                type.map(t -> new EntriesApi.EntrySession(
                                t.category().key(),
                                t.category().name(),
                                t.key(),
                                t.name(),
                                t.category().icon(),
                                t.burns(),
                                t.countsAsExercise()))
                        .orElse(null));
    }

    /** What every change needs to know about the user. */
    private final class Context {
        private final UUID userId;
        private final ZoneId zone;
        private final int cutoffHour;
        private final Map<UUID, MeasurementType> typesById = new HashMap<>();
        private Set<UUID> excluded;
        private SessionRegistry sessions;

        Context(UUID userId, ZoneId zone, int cutoffHour) {
            this.userId = userId;
            this.zone = zone;
            this.cutoffHour = cutoffHour;
        }

        UUID userId() {
            return userId;
        }

        ZoneId zone() {
            return zone;
        }

        int cutoffHour() {
            return cutoffHour;
        }

        LocalDate today() {
            return DayClock.currentDay(clock.instant(), zone, cutoffHour);
        }

        LocalTime localNow() {
            return clock.instant().atZone(zone).toLocalTime();
        }

        SessionRegistry sessions() {
            if (sessions == null) {
                sessions = sessionTypes.registry(userId);
            }
            return sessions;
        }

        boolean excluded(UUID entryId) {
            if (excluded == null) {
                excluded = overrideRepository.excludedEntryIds(userId);
            }
            return excluded.contains(entryId);
        }

        MeasurementType type(UUID typeId) {
            return typesById.computeIfAbsent(
                    typeId, id -> typeRepository.findByIdAndUserId(id, userId).orElseThrow());
        }
    }

    private Context context(UUID userId) {
        String timezone = users.findById(userId).orElseThrow().getTimezone();
        int cutoff = settings.value(userId, "day.cutoffHour").asInt();
        return new Context(userId, ZoneId.of(timezone), cutoff);
    }

    private void checkDate(Context context, LocalDate day, String where) {
        if (day.isAfter(context.today().plusDays(MAX_DAYS_AHEAD))) {
            throw Problems.badRequest(where + "entries can't be dated in the future.");
        }
        if (day.isBefore(LocalDate.of(1900, 1, 1))) {
            throw Problems.badRequest(where + "that date is too far back.");
        }
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    /** Precise from forms, imports and devices; estimated from chat and photos; reconstructed from back-fill. */
    static Provenance provenance(Provenance given, EntrySource source) {
        if (given != null) {
            return given;
        }
        return switch (source) {
            case CHAT, PHOTO -> Provenance.ESTIMATED;
            case BACKFILL, ESTIMATE -> Provenance.RECONSTRUCTED;
            case FORM, IMPORT, HEALTH_CONNECT, APPLE_HEALTH, WORKOUT, SOURCE -> Provenance.PRECISE;
        };
    }

    static BigDecimal confidence(BigDecimal given, Provenance provenance) {
        if (given != null) {
            return given;
        }
        return switch (provenance) {
            case PRECISE -> BigDecimal.ONE;
            case ESTIMATED -> new BigDecimal("0.70");
            case RECONSTRUCTED -> new BigDecimal("0.50");
        };
    }

    private static String names(List<Stored> stored) {
        List<String> names = stored.stream()
                .map(s -> s.state().path("description").asString(labelFor(s)))
                .toList();
        String joined = names.stream().limit(4).collect(Collectors.joining(", "));
        return names.size() > 4 ? joined + " and " + (names.size() - 4) + " more" : joined;
    }

    private static String labelFor(Stored s) {
        return s.entity() instanceof Measurement ? "a measurement" : "an entry";
    }

    private static String required(String description, String where) {
        if (description == null || description.isBlank()) {
            throw Problems.badRequest(where + "needs a description.");
        }
        return description.strip();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static FoodFields emptyFood() {
        return new FoodFields(null, null, null, null, null, null, null, null, null, null, null);
    }

    private static ActivityFields emptyActivity() {
        return new ActivityFields(null, null, null, null, null, null);
    }
}
