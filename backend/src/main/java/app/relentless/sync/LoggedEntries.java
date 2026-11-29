package app.relentless.sync;

import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.EntryPatch;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.logging.EntryService;
import app.relentless.logging.EntrySource;
import app.relentless.logging.Provenance;
import app.relentless.sync.seams.ActiveKcalMethod;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceEntry;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryChanges;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.LoggedDay;
import app.relentless.sync.seams.LoggedMeasurement;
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
import java.util.EnumSet;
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

/**
 * Device data as entries, written through the logging feature's {@link EntryService}: entries get
 * source {@code HEALTH_CONNECT}, provenance precise, and the app and device they came from
 * (FR-DEV-05), and every change is in a changeset with origin sync that can be undone (FR-HIST-01).
 *
 * <p>A batch's new entries are logged in one changeset for each app and device they came from (so
 * usually one or two), its updates in one and its deletes in one.
 *
 * <p>Daily totals become an activity of type {@value #DAY_TYPE}. Entries have no columns for total
 * calories, floors or how active calories were worked out, so those go in the entry's assumptions,
 * which is also where its working is shown.
 */
@Component
class LoggedEntries implements DeviceEntryWriter, EntryReader {

    static final String DAY_TYPE = "device_day";
    private static final String DESCRIPTION = "Health Connect sync";
    private static final int LOOK_BACK_DAYS = 60;

    private final EntryService entries;
    private final ProfileService profiles;

    LoggedEntries(EntryService entries, ProfileService profiles) {
        this.entries = entries;
        this.profiles = profiles;
    }

    // --- Writing ---

    @Override
    public Map<String, UUID> apply(UUID userId, EntryChanges changes) {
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
                    entries.logBound(userId, inputs, meta(provenance)).entries();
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
                    userId, patches, ChangeMeta.of(ChangeOrigin.SYNC).withDescription(DESCRIPTION));
        }

        List<UUID> deletes = changes.deletes().stream()
                .map(EntryChanges.Delete::entryId)
                .distinct()
                .toList();
        if (!deletes.isEmpty()) {
            entries.deleteBound(
                    userId, deletes, ChangeMeta.of(ChangeOrigin.SYNC).withDescription(DESCRIPTION));
        }
        return created;
    }

    private static ChangeMeta meta(DeviceProvenance provenance) {
        return new ChangeMeta(ChangeOrigin.SYNC, DESCRIPTION, null, null, provenance.dataOrigin(), provenance.device());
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
                decimal(exercise.activeKcal()),
                null);
    }

    private static List<String> exerciseNotes(DeviceExercise exercise) {
        List<String> notes = new ArrayList<>();
        Double total = exercise.totalKcal();
        if (total != null) {
            notes.add("Total calories %s kcal".formatted(whole(total)));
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
                    case TOTAL_MINUS_ESTIMATED_BMR -> "Active calories are total minus your Estimated BMR";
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
    private static String exerciseName(DeviceExercise exercise) {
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

    private static String activityType(String exerciseType) {
        String key = exerciseType
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (key.isEmpty() || !Character.isLetter(key.charAt(0))) {
            return "exercise";
        }
        return key.length() > 40 ? key.substring(0, 40) : key;
    }

    // --- Reading ---

    @Override
    public List<LoggedMeasurement> loggedMeasurements(UUID userId, String measurementType, Instant from, Instant to) {
        ZoneId zone = zone(userId);
        return measurements(userId, LocalDate.ofInstant(from, zone), LocalDate.ofInstant(to, zone)).stream()
                .filter(e -> e.source() != EntrySource.HEALTH_CONNECT)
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

    @Override
    public OptionalDouble latestDeviceValue(UUID userId, String measurementType, Instant atOrBefore) {
        ZoneId zone = zone(userId);
        LocalDate last = LocalDate.ofInstant(atOrBefore, zone);
        return measurements(userId, last.minusDays(LOOK_BACK_DAYS), last).stream()
                .filter(e -> e.source() == EntrySource.HEALTH_CONNECT)
                .filter(e -> measurementType.equals(e.measurement().typeKey()))
                .filter(e -> e.measurement().value() != null)
                .filter(e -> !instant(e, zone).isAfter(atOrBefore))
                .max(java.util.Comparator.comparing(e -> instant(e, zone)))
                .map(e -> OptionalDouble.of(e.measurement().value().doubleValue()))
                .orElse(OptionalDouble.empty());
    }

    @Override
    public LoggedDay loggedDay(UUID userId, LocalDate date) {
        Integer steps = null;
        Double kcal = null;
        for (Entry e : activities(userId, date)) {
            if (e.source() == EntrySource.HEALTH_CONNECT) {
                continue;
            }
            if (e.activity().steps() != null) {
                steps = (steps == null ? 0 : steps) + e.activity().steps();
            }
            if (e.activity().activeKcal() != null) {
                kcal = (kcal == null ? 0 : kcal) + e.activity().activeKcal().doubleValue();
            }
        }
        return new LoggedDay(steps, kcal);
    }

    @Override
    public Optional<DeviceDay> deviceDay(UUID userId, LocalDate date) {
        return activities(userId, date).stream()
                .filter(e -> e.source() == EntrySource.HEALTH_CONNECT)
                .filter(e -> DAY_TYPE.equals(e.activity().type()))
                .findFirst()
                .map(e -> new DeviceDay(
                        date,
                        e.activity().steps(),
                        null,
                        null,
                        e.activity().activeKcal() == null
                                ? null
                                : e.activity().activeKcal().doubleValue(),
                        ActiveKcalMethod.UNKNOWN,
                        e.activity().distanceKm() == null
                                ? null
                                : e.activity().distanceKm().doubleValue() * 1000,
                        null,
                        e.createdAt(),
                        new DeviceProvenance(
                                e.activity().sourceApp(), e.activity().sourceDevice())));
    }

    private List<Entry> measurements(UUID userId, LocalDate from, LocalDate to) {
        return entries.entriesBound(userId, from, to, EnumSet.of(app.relentless.logging.EntryKind.MEASUREMENT), false);
    }

    private List<Entry> activities(UUID userId, LocalDate date) {
        return entries.entriesBound(userId, date, date, EnumSet.of(app.relentless.logging.EntryKind.ACTIVITY), false);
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
