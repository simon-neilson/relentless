package app.relentless.sync;

import app.relentless.privacy.ExportContributor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exports what Health Connect brought in that has no entry of its own (sleep, heart rate), which
 * records were synced and what each became, and where syncing stands for each type. The entries
 * device data became are exported with the other entries.
 */
@Component
@Order(80)
class SyncExportContributor implements ExportContributor {

    private final HealthSyncStateRepository states;
    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final StepsByHourRepository stepsByHour;
    private final DeviceDayHubRepository hubDays;
    private final JsonMapper json;

    SyncExportContributor(
            HealthSyncStateRepository states,
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            StepsByHourRepository stepsByHour,
            DeviceDayHubRepository hubDays,
            JsonMapper json) {
        this.states = states;
        this.refs = refs;
        this.sleeps = sleeps;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.stepsByHour = stepsByHour;
        this.hubDays = hubDays;
        this.json = json;
    }

    @Override
    public String section() {
        return "deviceData";
    }

    @Override
    public DeviceData export(UUID userId) {
        return new DeviceData(
                states.findByUserId(userId).stream()
                        .map(s -> new TypeState(
                                s.getHub(),
                                s.getRecordType(),
                                s.getEnabled(),
                                s.getLastSyncedAt(),
                                s.getLastError(),
                                s.getLastErrorAt()))
                        .toList(),
                refs.findByUserIdOrderByRecordTypeAscRecordStartAtAsc(userId).stream()
                        .map(r -> new Record(
                                r.getSource(),
                                r.getRecordType(),
                                r.getExternalId(),
                                r.getEntityType(),
                                r.getEntityId(),
                                r.getLink().name().toLowerCase(java.util.Locale.ROOT),
                                r.getRecordStartAt(),
                                r.getRecordEndAt(),
                                r.getDataOrigin(),
                                r.getDevice(),
                                r.getReadingValue(),
                                r.getReadingValue2()))
                        .toList(),
                sleeps.findByUserIdOrderByStartAtAsc(userId).stream()
                        .map(s -> new Sleep(
                                s.getId(),
                                s.getSource(),
                                s.getOccurredOn(),
                                s.getStartAt(),
                                s.getEndAt(),
                                json.readTree(s.getStages()),
                                s.getDataOrigin(),
                                s.getDevice()))
                        .toList(),
                heartRateDays.findByUserIdOrderByDateAsc(userId).stream()
                        .map(h -> new HeartRateDay(
                                h.getDate(),
                                h.getMinBpm(),
                                h.getAvgBpm(),
                                h.getMaxBpm(),
                                h.getRestingBpm(),
                                h.getSamplesCount()))
                        .toList(),
                heartRateSamples.all(userId).stream()
                        .map(s -> new HeartRateSample(s.at(), s.bpm()))
                        .toList(),
                stepsByHour.findByUserIdOrderByDateAsc(userId).stream()
                        .map(s -> new StepsHourly(s.getDate(), json.readTree(s.getHours())))
                        .toList(),
                hubDays.findByUserIdOrderByDateAscHubAsc(userId).stream()
                        .map(d -> new HubTotals(d.getHub(), d.getDate(), json.readTree(d.getTotals())))
                        .toList());
    }

    record DeviceData(
            List<TypeState> types,
            List<Record> records,
            List<Sleep> sleep,
            List<HeartRateDay> heartRateDays,
            List<HeartRateSample> heartRateSamples,
            List<StepsHourly> stepsByHour,
            List<HubTotals> hubDayTotals) {}

    record TypeState(
            String hub,
            String type,
            @Nullable Boolean enabled,
            @Nullable Instant lastSyncedAt,
            @Nullable String lastError,
            @Nullable Instant lastErrorAt) {}

    record Record(
            String source,
            String type,
            String externalId,
            String storedAs,
            UUID storedId,
            String link,
            Instant startAt,
            Instant endAt,
            @Nullable String dataOrigin,
            @Nullable String device,
            @Nullable BigDecimal value,
            @Nullable BigDecimal value2) {}

    record Sleep(
            UUID id,
            String hub,
            LocalDate date,
            Instant startAt,
            Instant endAt,
            JsonNode stages,
            @Nullable String dataOrigin,
            @Nullable String device) {}

    record HeartRateDay(
            LocalDate date,
            @Nullable Short minBpm,
            @Nullable BigDecimal avgBpm,
            @Nullable Short maxBpm,
            @Nullable Short restingBpm,
            int samples) {}

    record HeartRateSample(Instant at, int bpm) {}

    record StepsHourly(LocalDate date, JsonNode hours) {}

    /** Each hub's own totals for a day (FR-DEV-12). */
    record HubTotals(String hub, LocalDate date, JsonNode totals) {}
}
