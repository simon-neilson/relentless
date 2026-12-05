package app.relentless.stats;

import app.relentless.engine.BodyProfile;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayRules;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Reading;
import app.relentless.engine.Timeline;
import app.relentless.sessions.SessionRegistry;
import app.relentless.stats.source.DailyEntries;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.MeasurementReading;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.UUID;

/**
 * One user's data as of now, read once per request: the day records, the weigh-ins, and the energy
 * model's timeline worked out from them with one parameter set. Other measurements are read when
 * first asked for.
 *
 * @param now when it was read
 * @param inputs each date's energy inputs, with the status in effect
 * @param earliest the first date with any data
 * @param sessions the person's session categories and types (FR-TRN-39)
 */
public record Snapshot(
        UUID userId,
        Instant now,
        LocalDate today,
        ZoneId zone,
        DayOfWeek weekStart,
        Optional<LocalDate> earliest,
        EngineParams params,
        BodyProfile profile,
        NavigableMap<LocalDate, DayRecord> records,
        NavigableMap<LocalDate, DayInput> inputs,
        Timeline timeline,
        DailyEntries entries,
        Map<String, List<MeasurementReading>> measurementCache,
        SessionRegistry sessions) {

    /**
     * The day a moment belongs to, as the person counts days (SPEC §5.1): before their day ends after
     * midnight, it's still the day before. The same rule gives {@link #today}.
     */
    public LocalDate dayOf(Instant at) {
        return DayRules.dayOf(at, zone, params.dayCutoffHour());
    }

    public ResolvedWindow resolve(Window window) {
        return window.resolve(today, weekStart, earliest);
    }

    /** How a day's steps became active kcal (§5.4), for its breakdown. */
    public StepsBurn stepsBurn(LocalDate date) {
        return SnapshotLoader.stepsBurn(
                records.get(date), SnapshotLoader.weighIns(measurements(SnapshotLoader.WEIGHT)), params);
    }

    /** The day's logged workouts' kcal (gym sessions and activities of a workout type), or null. */
    public Double loggedWorkoutsKcal(LocalDate date) {
        DayRecord record = records.get(date);
        return record == null ? null : record.movement().loggedWorkoutsKcal();
    }

    /**
     * The day's active burn in its categories, steps, workouts and other activities (with resting
     * burn, the four a day's burn is shared out between); null when they don't apply.
     */
    public EnergyParts.Categories categories(LocalDate date) {
        return EnergyParts.categories(inputs.get(date), loggedWorkoutsKcal(date), params);
    }

    /** The status in effect on a date; unlogged when there's no record, open from today on. */
    public DayStatus status(LocalDate date) {
        DayInput input = inputs.get(date);
        if (input != null) {
            return input.status();
        }
        return date.isBefore(today) ? DayStatus.UNLOGGED : DayStatus.OPEN;
    }

    /** Every reading of a measurement type, from the first data to today. */
    public List<MeasurementReading> measurements(String typeKey) {
        return measurementCache.computeIfAbsent(
                typeKey,
                key -> earliest.isEmpty() ? List.of() : entries.measurements(userId, key, earliest.get(), today));
    }

    /** A measurement type's readings, as the engine reads them. */
    public List<Reading> readings(String typeKey) {
        return toReadings(measurements(typeKey));
    }

    static List<Reading> toReadings(List<MeasurementReading> readings) {
        return readings.stream()
                .map(r -> new Reading(r.date(), r.occurredAt(), r.value(), r.definitionGroup(), r.provenance()))
                .toList();
    }

    static Map<String, List<MeasurementReading>> cache() {
        return new HashMap<>();
    }
}
