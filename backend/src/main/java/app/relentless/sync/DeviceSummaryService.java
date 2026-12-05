package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.db.TransactionMemo;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each day's sleep, heart rate and steps hour by hour as daily summaries (FR-DEV-02), for charts (FR-TRD-02) and for the
 * coach, which only ever sees device data this way, never raw samples. Steps, calories and
 * measurements are entries, so they're read with the other entries.
 */
@Service
public class DeviceSummaryService {

    /** Stages that aren't sleep. */
    private static final Set<String> AWAKE = Set.of("awake", "outOfBed", "awakeInBed");

    static final int MAX_DAYS = 366;

    private final HealthConnectTypes types;
    private final HealthSyncStateRepository states;
    private final SleepSessionRepository sleeps;
    private final HrDailyRepository heartRateDays;
    private final StepsByHourRepository stepsByHour;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;

    DeviceSummaryService(
            HealthConnectTypes types,
            HealthSyncStateRepository states,
            SleepSessionRepository sleeps,
            HrDailyRepository heartRateDays,
            StepsByHourRepository stepsByHour,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json) {
        this.types = types;
        this.states = states;
        this.sleeps = sleeps;
        this.heartRateDays = heartRateDays;
        this.stepsByHour = stepsByHour;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public SyncApi.DeviceDailySummaries daily(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        return dailyBound(userId, from, to, false);
    }

    /**
     * {@link #daily} for callers bound to the user.
     *
     * @param forCoach leave out types the registry says Claude doesn't see
     */
    // The day tool (get_day) shows these with forCoach true; the stats metrics heart.* and sleep.*
    // read them with false (DeviceMetrics).
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SyncApi.DeviceDailySummaries dailyBound(UUID userId, LocalDate from, LocalDate to, boolean forCoach) {
        // Each heart.* and sleep.* metric reads the same days, often several in one request.
        return TransactionMemo.get(
                List.of("device-daily", userId, from, to, forCoach), () -> read(userId, from, to, forCoach));
    }

    private SyncApi.DeviceDailySummaries read(UUID userId, LocalDate from, LocalDate to, boolean forCoach) {
        if (to.isBefore(from) || from.plusDays(MAX_DAYS).isBefore(to)) {
            throw new ErrorResponseException(
                    HttpStatus.BAD_REQUEST,
                    ProblemDetail.forStatusAndDetail(
                            HttpStatus.BAD_REQUEST, "A range runs forwards, for at most a year."),
                    null);
        }
        Set<String> enabled = SyncStatusService.enabledKeysAcrossHubs(types, states.findByUserId(userId));
        boolean sleepShown = shown("sleep", enabled, forCoach);
        boolean heartShown = shown("heartRate", enabled, forCoach);
        boolean stepsShown = shown("steps", enabled, forCoach);

        Map<LocalDate, List<SleepSession>> sleepByDay = sleepShown
                ? sleepsBetween(userId, from, to).stream()
                        .collect(Collectors.groupingBy(SleepSession::getOccurredOn, TreeMap::new, Collectors.toList()))
                : Map.of();
        Map<LocalDate, HrDaily> heartByDay = heartShown
                ? heartRateDays.findByUserIdAndDateBetweenOrderByDateAsc(userId, from, to).stream()
                        .collect(Collectors.toMap(HrDaily::getDate, h -> h))
                : Map.of();

        Map<LocalDate, List<Integer>> stepsByDay = stepsShown
                ? stepsByHour.findByUserIdAndDateBetweenOrderByDateAsc(userId, from, to).stream()
                        .collect(Collectors.toMap(StepsByHour::getDate, s -> hours(s.getHours())))
                : Map.of();

        Set<LocalDate> dates = new TreeSet<>(sleepByDay.keySet());
        dates.addAll(heartByDay.keySet());
        dates.addAll(stepsByDay.keySet());
        List<SyncApi.DeviceDailySummary> days = new ArrayList<>();
        for (LocalDate date : dates) {
            List<SleepSession> sessions = sleepByDay.get(date);
            HrDaily heart = heartByDay.get(date);
            days.add(new SyncApi.DeviceDailySummary(
                    date,
                    sessions == null ? null : sleep(sessions),
                    heart == null ? null : heart(heart),
                    stepsByDay.get(date)));
        }
        return new SyncApi.DeviceDailySummaries(days);
    }

    private List<Integer> hours(String json) {
        List<Integer> hours = new ArrayList<>();
        this.json.readTree(json).forEach(hour -> hours.add(hour.intValue()));
        return hours;
    }

    private boolean shown(String key, Set<String> enabled, boolean forCoach) {
        return enabled.contains(key)
                && (!forCoach || types.find(key).map(DataType::claudeSees).orElse(false));
    }

    /**
     * The sleep sessions of these days. A read-only request that asks for several spans (this week,
     * last week, the normal) reads the days that cover them all once: each session carries its
     * stages, so each read is large.
     */
    private List<SleepSession> sleepsBetween(UUID userId, LocalDate from, LocalDate to) {
        SleepRead read = TransactionMemo.get(List.of("sleep-read", userId), SleepRead::new);
        boolean far = read.sessions != null
                && (to.isBefore(read.from.minusDays(SLEEP_JOIN_DAYS))
                        || from.isAfter(read.to.plusDays(SLEEP_JOIN_DAYS)));
        if (far) {
            // Far from what's held: read just these days rather than everything between.
            return sleeps.findByUserIdAndOccurredOnBetweenOrderByStartAtAsc(userId, from, to);
        }
        if (read.sessions == null || from.isBefore(read.from) || to.isAfter(read.to)) {
            LocalDate start = read.sessions == null || from.isBefore(read.from) ? from : read.from;
            LocalDate end = read.sessions == null || to.isAfter(read.to) ? to : read.to;
            read.sessions = sleeps.findByUserIdAndOccurredOnBetweenOrderByStartAtAsc(userId, start, end);
            read.from = start;
            read.to = end;
        }
        return read.sessions.stream()
                .filter(s ->
                        !s.getOccurredOn().isBefore(from) && !s.getOccurredOn().isAfter(to))
                .toList();
    }

    /** How far apart two spans may be and still be read as one. */
    private static final int SLEEP_JOIN_DAYS = 31;

    /** The days of sleep read so far in this request. */
    private static final class SleepRead {
        @Nullable
        List<SleepSession> sessions;

        LocalDate from = LocalDate.MAX;
        LocalDate to = LocalDate.MIN;
    }

    SyncApi.SleepSummary sleep(List<SleepSession> sessions) {
        List<SleepSession> ordered = sessions.stream()
                .sorted(Comparator.comparing(SleepSession::getStartAt))
                .toList();
        long inBed = 0;
        long asleep = 0;
        long deep = 0;
        long light = 0;
        long rem = 0;
        long awake = 0;
        boolean staged = false;
        for (SleepSession session : ordered) {
            inBed += Duration.between(session.getStartAt(), session.getEndAt()).toSeconds();
            JsonNode stages = json.readTree(session.getStages());
            if (stages.isEmpty()) {
                asleep += Duration.between(session.getStartAt(), session.getEndAt())
                        .toSeconds();
                continue;
            }
            staged = true;
            for (JsonNode stage : stages) {
                String name = stage.get("stage").stringValue();
                long seconds = Duration.between(
                                Instant.parse(stage.get("startAt").stringValue()),
                                Instant.parse(stage.get("endAt").stringValue()))
                        .toSeconds();
                switch (name) {
                    case "deep" -> deep += seconds;
                    case "light" -> light += seconds;
                    case "rem" -> rem += seconds;
                    default -> {
                        if (AWAKE.contains(name)) {
                            awake += seconds;
                        }
                    }
                }
                if (!AWAKE.contains(name)) {
                    asleep += seconds;
                }
            }
        }
        return new SyncApi.SleepSummary(
                ordered.size(),
                ordered.getFirst().getStartAt(),
                ordered.stream()
                        .map(SleepSession::getEndAt)
                        .max(Comparator.naturalOrder())
                        .orElseThrow(),
                minutes(asleep),
                minutes(inBed),
                staged ? minutes(deep) : null,
                staged ? minutes(light) : null,
                staged ? minutes(rem) : null,
                staged ? minutes(awake) : null);
    }

    private static SyncApi.HeartRateSummary heart(HrDaily day) {
        java.math.BigDecimal average = day.getAvgBpm();
        return new SyncApi.HeartRateSummary(
                integer(day.getMinBpm()),
                average == null ? null : average.doubleValue(),
                integer(day.getMaxBpm()),
                integer(day.getRestingBpm()),
                day.getSamplesCount());
    }

    private static @Nullable Integer integer(@Nullable Short value) {
        return value == null ? null : value.intValue();
    }

    private static int minutes(long seconds) {
        return (int) Math.round(seconds / 60.0);
    }
}
