package app.relentless.sync;

import app.relentless.sync.SyncApi.DeviceDayTotals;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.EntryKind;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * A sync batch's daily totals: steps, calories, distance and floors (FR-DEV-06). Each day, for each
 * type, the app with the largest total wins ({@link LargestApps}, D74); active calories are total
 * minus basal where no app shares them ({@link BmrInForce}); the day has one device entry, with the
 * larger of the hubs' figures (FR-DEV-12).
 */
@Component
class DailyTotalsIngest {

    private final DeviceDays deviceDays;
    private final ExternalRefRepository refs;
    private final StepsByHourRepository stepsByHour;
    private final BmrInForce bmr;
    private final JsonMapper json;

    DailyTotalsIngest(
            DeviceDays deviceDays,
            ExternalRefRepository refs,
            StepsByHourRepository stepsByHour,
            BmrInForce bmr,
            JsonMapper json) {
        this.deviceDays = deviceDays;
        this.refs = refs;
        this.stepsByHour = stepsByHour;
        this.bmr = bmr;
        this.json = json;
    }

    void take(SyncBatch batch, DeviceDayTotals sent) {
        // From each app's totals, the largest of each type (D74); a phone from before chose already.
        DeviceDayTotals totals = LargestApps.choose(sent);
        if (OwnRecords.allOwn(totals.dataOrigins())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("steps", totals.steps());
        values.put("totalCalories", totals.totalKcal());
        values.put("activeCalories", totals.activeKcal());
        values.put("distance", totals.distanceM());
        values.put("floors", totals.floors());

        Map<String, Number> present = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            if (batch.enabled(key, StoredAs.DAILY_ACTIVITY) == null) {
                batch.skipped++;
            } else {
                present.put(key, value);
            }
        });

        LocalDate date = totals.date();
        Instant dayStart = date.atStartOfDay(batch.zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(batch.zone).toInstant();
        Instant until = totals.asOf().isBefore(dayEnd) ? totals.asOf() : dayEnd;
        Map<Hub, Map<String, ExternalRef>> refsByHub = deviceDays.refs(batch.userId, date);
        Map<String, ExternalRef> existing = refsByHub.getOrDefault(batch.hub, Map.of());
        if (present.isEmpty() && existing.isEmpty()) {
            return;
        }

        Double fromRecords = (Double) present.get("activeCalories");
        Double totalKcal = (Double) present.get("totalCalories");
        ActiveEnergy.Result active =
                bmr.work(batch, fromRecords, totalKcal, until, date, Duration.between(dayStart, until));

        // A total's version is its value; total calories also carry what active was worked out
        // from, so a new BMR record works the day out again.
        Map<String, String> versions = new LinkedHashMap<>();
        present.forEach((key, value) -> versions.put(key, value.toString()));
        if (versions.containsKey("totalCalories")) {
            versions.put("totalCalories", versions.get("totalCalories") + "|" + active.method() + "|" + active.kcal());
        }
        boolean unchanged = existing.keySet().equals(versions.keySet())
                && versions.entrySet().stream()
                        .allMatch(e -> existing.get(e.getKey()).getVersion().equals(e.getValue()));
        if (unchanged) {
            batch.unchanged++;
            return;
        }

        String origins = totals.dataOrigins() == null || totals.dataOrigins().isEmpty()
                ? null
                : String.join(",", totals.dataOrigins());
        existing.forEach((key, ref) -> {
            if (!versions.containsKey(key)) {
                refs.delete(ref);
            }
        });
        HubDay mine = new HubDay(
                (Integer) present.get("steps"),
                present.containsKey("steps") ? totals.stepsByHour() : null,
                totalKcal,
                active.kcal(),
                active.method(),
                (Double) present.get("distance"),
                (Double) present.get("floors"),
                totals.asOf(),
                origins);
        deviceDays.store(batch.userId, batch.hub, date, mine);

        // The day has one device entry, whichever hub made it, with the larger of the hubs' figures
        // (FR-DEV-12). With one phone, it's that phone's day as before.
        List<HubDay> days = new ArrayList<>(HubDay.present(List.of(mine)));
        days.addAll(deviceDays.others(batch.userId, date, batch.hub, refsByHub));
        UUID entryId = DeviceDays.entryId(refsByHub).orElse(null);
        if (days.isEmpty()) {
            // Every total of the day has gone: so does its entry.
            saveHours(batch, date, null);
            if (entryId != null) {
                batch.delete(EntryKind.ACTIVITY, entryId);
            }
            batch.deleted++;
            return;
        }
        HubDay combined = HubDay.combine(days);
        saveHours(batch, date, combined.steps() == null ? null : combined.stepsByHour());
        DeviceDay day = combined.asEntry(date);
        Consumer<UUID> point = entityId -> versions.forEach((key, version) -> {
            ExternalRef ref = existing.getOrDefault(
                    key, new ExternalRef(batch.userId, batch.hub.id(), key, DeviceDays.externalId(key, date)));
            ref.point(SyncIngestService.ACTIVITY_ENTRY, entityId, RefLink.OWN, version, dayStart, until, origins, null);
            refs.save(ref);
        });
        if (entryId == null) {
            batch.create(day, point);
            batch.created++;
        } else {
            batch.update(entryId, day);
            point.accept(entryId);
            batch.updated++;
        }
    }

    /** Keeps the day's steps hour by hour, or removes them when the day has no steps any more. */
    private void saveHours(SyncBatch batch, LocalDate date, @Nullable List<Integer> hours) {
        Optional<StepsByHour> stored = stepsByHour.findByUserIdAndDate(batch.userId, date);
        if (hours == null) {
            stored.ifPresent(stepsByHour::delete);
            return;
        }
        StepsByHour row = stored.orElseGet(() -> new StepsByHour(batch.userId, date));
        row.setHours(json.writeValueAsString(hours));
        stepsByHour.save(row);
    }
}
