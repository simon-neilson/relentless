package app.relentless.stats;

import app.relentless.common.db.TransactionMemo;
import app.relentless.engine.BodyProfile;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayRules;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineInputs;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Timeline;
import app.relentless.stats.source.DailyEntries;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.MeasurementReading;
import app.relentless.user.ProfileResponse;
import app.relentless.user.ProfileService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads a {@link Snapshot} of one user's data. Runs inside a transaction bound to the user. */
@Component
public class SnapshotLoader {

    static final String WEIGHT = "weight";

    private final DailyEntries entries;
    private final ProfileService profiles;
    private final EngineSettings engineSettings;
    private final EnergyModel model;
    private final Clock clock;

    SnapshotLoader(
            DailyEntries entries,
            ProfileService profiles,
            EngineSettings engineSettings,
            EnergyModel model,
            Clock clock) {
        this.entries = entries;
        this.profiles = profiles;
        this.engineSettings = engineSettings;
        this.model = model;
        this.clock = clock;
    }

    /** With the user's own parameters. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Snapshot load(UUID userId) {
        // Many screens load it more than once in one request (a goal's progress, then its metric's
        // state), and it reads the person's whole history each time.
        return TransactionMemo.get(List.of("snapshot", userId), () -> load(userId, null));
    }

    /**
     * With some parameters changed, for the preview (FR-ENG-02).
     *
     * @param changes setting values to use instead of the user's, or null for none
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Snapshot load(UUID userId, Map<String, ?> changes) {
        EngineParams params = engineSettings.forUser(userId);
        if (changes != null && !changes.isEmpty()) {
            params = params.with(changes);
        }
        ProfileResponse profile = profiles.getBound(userId);
        ZoneId zone = ZoneId.of(profile.timezone());
        Instant now = clock.instant();
        LocalDate today = DayRules.today(now, zone, params.dayCutoffHour());
        BodyProfile body = new BodyProfile(
                profile.dob(),
                profile.sex(),
                profile.heightCm() == null ? null : profile.heightCm().doubleValue());

        Optional<LocalDate> earliest = entries.earliestDate(userId).filter(d -> !d.isAfter(today));
        NavigableMap<LocalDate, DayRecord> records = new TreeMap<>();
        NavigableMap<LocalDate, DayInput> inputs = new TreeMap<>();
        List<MeasurementReading> weight = List.of();
        if (earliest.isPresent()) {
            weight = entries.measurements(userId, WEIGHT, earliest.get(), today);
            NavigableMap<LocalDate, Double> weighIns = weighIns(weight);
            for (DayRecord record : entries.days(userId, earliest.get(), today)) {
                records.put(record.date(), record);
                // The entries model knows reopened days; otherwise the cut-off rule decides.
                DayStatus status = record.status() != null
                        ? record.status()
                        : DayRules.effectiveStatus(
                                record.date(), null, record.entryCount() > 0, now, zone, params.dayCutoffHour());
                inputs.put(
                        record.date(),
                        toInput(
                                record,
                                status,
                                stepsBurn(record, weighIns, params).kcal()));
            }
        }
        Map<String, List<MeasurementReading>> cache = Snapshot.cache();
        cache.put(WEIGHT, weight);
        Timeline timeline = model.run(
                new EngineInputs(new ArrayList<>(inputs.values()), Snapshot.toReadings(weight), body), params, today);
        return new Snapshot(
                userId,
                now,
                today,
                zone,
                profile.weekStart(),
                earliest,
                params,
                body,
                records,
                inputs,
                timeline,
                entries,
                cache,
                entries.sessionRegistry(userId));
    }

    private static DayInput toInput(DayRecord record, DayStatus status, Double stepsKcal) {
        Double kcal = record.nutrition() == null ? null : record.nutrition().kcal();
        return new DayInput(
                record.date(),
                status,
                kcal,
                record.intakeMix(),
                record.deviceActiveKcal(),
                record.loggedActiveKcal(),
                stepsKcal,
                record.movement().deviceWorkoutsKcal(),
                record.activeOverridden(),
                record.closedByHand());
    }

    /** The last weigh-in of each day. */
    static NavigableMap<LocalDate, Double> weighIns(List<MeasurementReading> weight) {
        NavigableMap<LocalDate, Double> byDay = new TreeMap<>();
        for (MeasurementReading reading : weight) {
            byDay.put(reading.date(), reading.value());
        }
        return byDay;
    }

    /**
     * The day's steps as active kcal (§5.4, {@link StepsBurn}): all the device's steps (or steps set
     * by hand), by the distance they covered where it's known, plus floors climbed, at the latest
     * weigh-in on or before the day, or the first after it. No kcal without steps or any weigh-in.
     */
    static StepsBurn stepsBurn(DayRecord record, NavigableMap<LocalDate, Double> weighIns, EngineParams params) {
        if (record == null || record.burnSteps() == null || record.burnSteps() <= 0) {
            return StepsBurn.NONE;
        }
        Map.Entry<LocalDate, Double> weight = weighIns.floorEntry(record.date());
        if (weight == null) {
            weight = weighIns.ceilingEntry(record.date());
        }
        return StepsBurn.of(record.burnSteps(), record.movement(), weight == null ? null : weight.getValue(), params);
    }
}
