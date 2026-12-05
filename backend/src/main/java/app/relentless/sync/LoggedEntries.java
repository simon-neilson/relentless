package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.logging.EntryService;
import app.relentless.logging.Provenance;
import app.relentless.sync.seams.ActiveKcalMethod;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceEntry;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryChanges;
import app.relentless.sync.seams.LoggedMeasurement;
import app.relentless.sync.seams.StoredReading;
import app.relentless.user.ProfileService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;

/**
 * Device data as entries, written through the logging feature's {@link EntryService}: entries get
 * the source of the hub they came through ({@code HEALTH_CONNECT}, {@code APPLE_HEALTH}), provenance precise, and the app and device they came from
 * (FR-DEV-05), and every change is in a changeset with origin sync that can be undone (FR-HIST-01).
 *
 * <p>A batch's new entries are logged in one changeset for each app and device they came from (so
 * usually one or two), its updates in one and its deletes in one.
 *
 * <p>Daily totals become an activity of type {@value #DAY_TYPE}. Entries have no columns for total
 * calories, floors or how active calories were worked out, so those go in the entry's assumptions,
 * which is also where its working is shown. An exercise session's active calories go there too, not
 * in the entry's own figure: the day's total already includes them, and the effective device figure
 * adds up every device activity of the day.
 */
@Component
class LoggedEntries {

    static final String DAY_TYPE = "device_day";
    private static final int LOOK_BACK_DAYS = 60;

    private final EntryService entries;
    private final ProfileService profiles;

    LoggedEntries(EntryService entries, ProfileService profiles) {
        this.entries = entries;
        this.profiles = profiles;
    }

    // --- Writing ---

    /**
     * Writes device data as entries, through the logging feature's {@code EntryService}, which owns
     * entries and their history: applies a batch's changes. Called inside the sync's transaction,
     * already bound to the user for row-level security. An update or delete of an entry the user has
     * since deleted in the app is skipped: their choice stands.
     *
     * @param hub the hub the changes came through, which new entries take as their source
     * @return the id of each created entry, by the key given with it
     */
    Map<String, UUID> apply(UUID userId, EntryChanges changes, Hub hub) {
        ZoneId zone = zone(userId);
        Map<String, UUID> created = new HashMap<>();

        // New entries, one changeset for each app and device, since entries take theirs from it.
        Map<DeviceProvenance, List<EntryChanges.Create>> byOrigin = new LinkedHashMap<>();
        for (EntryChanges.Create create : changes.creates()) {
            byOrigin.computeIfAbsent(create.entry().provenance(), p -> new ArrayList<>())
                    .add(create);
        }
        byOrigin.forEach((provenance, creates) -> {
            List<EntryInput> inputs =
                    creates.stream().map(c -> input(c.entry(), zone)).toList();
            List<Entry> saved =
                    entries.logBound(userId, inputs, meta(hub, provenance)).entries();
            for (int i = 0; i < creates.size(); i++) {
                created.put(creates.get(i).key(), saved.get(i).id());
            }
        });

        // An entry the user has deleted in the app stays deleted.
        Map<UUID, EntryPatch> patches = new LinkedHashMap<>();
        for (EntryChanges.Update update : changes.updates()) {
            if (!entries.get(userId, update.entryId()).deleted()) {
                patches.put(update.entryId(), patch(update.entry(), zone));
            }
        }
        if (!patches.isEmpty()) {
            entries.updateBound(
                    userId, patches, ChangeMeta.of(ChangeOrigin.SYNC).withDescription(description(hub)));
        }

        List<UUID> deletes = changes.deletes().stream()
                .map(EntryChanges.Delete::entryId)
                .distinct()
                .toList();
        if (!deletes.isEmpty()) {
            entries.deleteBound(
                    userId, deletes, ChangeMeta.of(ChangeOrigin.SYNC).withDescription(description(hub)));
        }
        return created;
    }

    /** As the history shows it: "Health Connect sync", "Apple Health sync". */
    static String description(Hub hub) {
        return hub.label() + " sync";
    }

    private static ChangeMeta meta(Hub hub, DeviceProvenance provenance) {
        return new ChangeMeta(
                ChangeOrigin.SYNC,
                description(hub),
                null,
                null,
                provenance.dataOrigin(),
                provenance.device(),
                hub.entrySource());
    }

    private static EntryInput input(DeviceEntry entry, ZoneId zone) {
        return switch (entry) {
            case DeviceDay day ->
                new EntryInput(
                        app.relentless.logging.EntryKind.ACTIVITY,
                        day.date(),
                        null,
                        "Daily activity",
                        Provenance.PRECISE,
                        null,
                        dayNotes(day),
                        null,
                        dayFields(day),
                        null);
            case DeviceExercise exercise ->
                new EntryInput(
                        app.relentless.logging.EntryKind.ACTIVITY,
                        LocalDate.ofInstant(exercise.startAt(), zone),
                        time(exercise.startAt(), zone),
                        exerciseName(exercise),
                        Provenance.PRECISE,
                        null,
                        exerciseNotes(exercise),
                        null,
                        exerciseFields(exercise),
                        null);
            case DeviceMeasurement measurement ->
                new EntryInput(
                        app.relentless.logging.EntryKind.MEASUREMENT,
                        LocalDate.ofInstant(measurement.at(), zone),
                        time(measurement.at(), zone),
                        null,
                        Provenance.PRECISE,
                        null,
                        null,
                        null,
                        null,
                        measurementFields(measurement));
        };
    }

    private static EntryPatch patch(DeviceEntry entry, ZoneId zone) {
        EntryInput input = input(entry, zone);
        return new EntryPatch(
                input.occurredOn(),
                input.time(),
                input.time() == null ? Boolean.TRUE : null,
                input.description(),
                null,
                null,
                input.assumptions() == null ? List.of() : input.assumptions(),
                null,
                input.activity(),
                input.measurement());
    }

    private static ActivityFields dayFields(DeviceDay day) {
        return new ActivityFields(DAY_TYPE, null, day.steps(), km(day.distanceM()), decimal(day.activeKcal()), null);
    }

    private static List<String> dayNotes(DeviceDay day) {
        List<String> notes = new ArrayList<>();
        Double total = day.totalKcal();
        if (total != null) {
            notes.add("Total calories %s kcal".formatted(whole(total)));
        }
        activeNote(day.activeKcalMethod()).ifPresent(notes::add);
        Double floors = day.floors();
        if (floors != null) {
            notes.add("Floors climbed %s".formatted(whole(floors)));
        }
        return notes;
    }

    private static ActivityFields exerciseFields(DeviceExercise exercise) {
        return new ActivityFields(
                activityType(exercise.exerciseType()),
                BigDecimal.valueOf(exercise.durationMinutes()),
                null,
                km(exercise.distanceM()),
                // The day's device total already has these: counting them here too would count them twice.
                null,
                null);
    }

    private static List<String> exerciseNotes(DeviceExercise exercise) {
        List<String> notes = new ArrayList<>();
        Double total = exercise.totalKcal();
        if (total != null) {
            notes.add("Total calories %s kcal".formatted(whole(total)));
        }
        Double active = exercise.activeKcal();
        if (active != null) {
            notes.add("Active calories %s kcal, counted in the day's total".formatted(whole(active)));
        }
        activeNote(exercise.activeKcalMethod()).ifPresent(notes::add);
        Double average = exercise.avgHeartRate();
        if (average != null) {
            notes.add("Heart rate average %s, range %s to %s bpm"
                    .formatted(
                            whole(average),
                            Objects.toString(exercise.minHeartRate(), "?"),
                            Objects.toString(exercise.maxHeartRate(), "?")));
        }
        return notes;
    }

    private static Optional<String> activeNote(ActiveKcalMethod method) {
        return Optional.ofNullable(
                switch (method) {
                    case RECORDS -> "Active calories as shared by the app";
                    case TOTAL_MINUS_BMR_RECORD -> "Active calories are total minus the basal metabolic rate record";
                    case TOTAL_MINUS_ESTIMATED_BMR -> "Active calories are total minus your resting burn";
                    case UNKNOWN -> null;
                });
    }

    private static MeasurementFields measurementFields(DeviceMeasurement measurement) {
        return new MeasurementFields(
                measurement.measurementType(),
                BigDecimal.valueOf(measurement.value()),
                decimalOrNull(measurement.value2()),
                null,
                null,
                null);
    }

    /** "STRENGTH_TRAINING" becomes "Strength training". */
    static String exerciseName(DeviceExercise exercise) {
        String title = exercise.title();
        if (title != null && !title.isBlank()) {
            return title.strip();
        }
        String words = exercise.exerciseType()
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .strip();
        return words.isEmpty() ? "Exercise" : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    static String activityType(String exerciseType) {
        String key = exerciseType
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (key.isEmpty() || !Character.isLetter(key.charAt(0))) {
            return "exercise";
        }
        return key.length() > 40 ? key.substring(0, 40) : key;
    }

    // --- Reading, for the overlap rules, inside a transaction bound to the user ---

    /** Measurements of a type logged by hand (not from a device) between two times, not deleted. */
    List<LoggedMeasurement> loggedMeasurements(UUID userId, String measurementType, Instant from, Instant to) {
        ZoneId zone = zone(userId);
        return measurements(userId, measurementType, LocalDate.ofInstant(from, zone), LocalDate.ofInstant(to, zone))
                .stream()
                .filter(e -> !e.source().isDevice())
                .filter(e -> measurementType.equals(e.measurement().typeKey()))
                .filter(e -> e.time() != null && e.measurement().value() != null)
                .map(e -> new LoggedMeasurement(
                        e.id(),
                        instant(e, zone),
                        e.measurement().value().doubleValue(),
                        e.measurement().value2() == null
                                ? null
                                : e.measurement().value2().doubleValue()))
                .filter(m -> !m.at().isBefore(from) && !m.at().isAfter(to))
                .toList();
    }

    /** The latest device reading of a measurement type at or before a time, such as the BMR in force. */
    OptionalDouble latestDeviceValue(UUID userId, String measurementType, Instant atOrBefore) {
        ZoneId zone = zone(userId);
        LocalDate last = LocalDate.ofInstant(atOrBefore, zone);
        return measurements(userId, measurementType, last.minusDays(LOOK_BACK_DAYS), last).stream()
                .filter(e -> e.source().isDevice())
                .filter(e -> measurementType.equals(e.measurement().typeKey()))
                .filter(e -> e.measurement().value() != null)
                .filter(e -> !instant(e, zone).isAfter(atOrBefore))
                .max(java.util.Comparator.comparing(e -> instant(e, zone)))
                .map(e -> OptionalDouble.of(e.measurement().value().doubleValue()))
                .orElse(OptionalDouble.empty());
    }

    /** A device reading's entry as it stands; empty if it has no value to weigh. */
    Optional<StoredReading> deviceReading(UUID userId, UUID entryId) {
        Entry entry = entries.getBound(userId, entryId);
        if (entry.measurement() == null || entry.measurement().value() == null) {
            return Optional.empty();
        }
        BigDecimal value2 = entry.measurement().value2();
        return Optional.of(new StoredReading(
                entry.measurement().value().doubleValue(),
                value2 == null ? null : value2.doubleValue(),
                entry.deleted()));
    }

    /** Whether a device's entry is still there: the user hasn't deleted it in the app. */
    boolean deviceEntryLive(UUID userId, UUID entryId) {
        try {
            return !entries.getBound(userId, entryId).deleted();
        } catch (ErrorResponseException e) {
            return false;
        }
    }

    /** One type's measurements: reading every type would pull a watch's thousands of readings each time. */
    private List<Entry> measurements(UUID userId, String measurementType, LocalDate from, LocalDate to) {
        return entries.measurementsBound(userId, measurementType, from, to);
    }

    // --- Helpers ---

    private ZoneId zone(UUID userId) {
        return ZoneId.of(profiles.get(userId).timezone());
    }

    private static LocalTime time(Instant at, ZoneId zone) {
        return LocalTime.ofInstant(at.truncatedTo(ChronoUnit.SECONDS), zone);
    }

    private static Instant instant(Entry e, ZoneId zone) {
        LocalTime time = e.time() == null ? LocalTime.MIDNIGHT : e.time();
        return LocalDateTime.of(e.occurredOn(), time).atZone(zone).toInstant();
    }

    private static @Nullable BigDecimal decimal(@Nullable Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    private static @Nullable BigDecimal decimalOrNull(@Nullable Double value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    private static @Nullable BigDecimal km(@Nullable Double metres) {
        return metres == null ? null : BigDecimal.valueOf(metres / 1000).setScale(3, RoundingMode.HALF_UP);
    }

    private static String whole(double value) {
        return "%,d".formatted(Math.round(value));
    }
}
