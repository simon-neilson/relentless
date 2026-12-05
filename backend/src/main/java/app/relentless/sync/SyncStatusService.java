package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import app.relentless.sync.SyncApi.TypeHealth;
import app.relentless.user.ProfileService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Where syncing stands for each data type (FR-DEV-07), and switching types on and off (FR-DEV-02).
 *
 * <p>A type's health is one of: off; an error from its last read; waiting (on if shared, and nothing
 * has arrived, so it isn't counted as missing); no data; stale (it usually arrives, by the
 * registry's {@code staleAfterHours} or its own learned rhythm, and hasn't lately, for example when
 * the watch hasn't synced to the phone); or OK. A stale type the user chose to ignore stays stale but
 * is marked ignored, until newer data of it arrives.
 */
@Service
public class SyncStatusService {

    /** How far back a type's rhythm is learned from, up to its newest record. */
    static final int RHYTHM_WINDOW_DAYS = 60;

    /** The fewest days with data that a rhythm is learned from. */
    static final int RHYTHM_MIN_DAYS = 4;

    /** Quiet after this many usual gaps without data. */
    static final int RHYTHM_GAPS = 3;

    /** A learned rhythm is never quiet sooner than this. */
    static final Duration RHYTHM_FLOOR = Duration.ofDays(2);

    /** How far back the devices and apps that sent a type are listed. */
    static final Duration SOURCES_SINCE = Duration.ofDays(90);

    private final HealthConnectTypes types;
    private final HealthSyncStateRepository states;
    private final ExternalRefRepository refs;
    private final HrDailyRepository heartRateDays;
    private final SettingsService settings;
    private final ProfileService profiles;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;
    private final SourceNames names;

    SyncStatusService(
            HealthConnectTypes types,
            HealthSyncStateRepository states,
            ExternalRefRepository refs,
            HrDailyRepository heartRateDays,
            SettingsService settings,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            Clock clock,
            SourceNames names) {
        this.types = types;
        this.states = states;
        this.refs = refs;
        this.heartRateDays = heartRateDays;
        this.settings = settings;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
        this.names = names;
    }

    /** The status of the hub the user syncs from most recently: Health Connect if neither yet. */
    @Transactional(readOnly = true)
    public SyncApi.SyncStatus status(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return statusBound(userId);
    }

    /**
     * As {@link #status(UUID)}, under the binding the caller's transaction already has: the user's
     * own, or a share a manager reads through (FR-SHR-07), which shows no sync state.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SyncApi.SyncStatus statusBound(UUID userId) {
        return build(userId, currentHub(states.findByUserId(userId)));
    }

    @Transactional(readOnly = true)
    public SyncApi.SyncStatus status(UUID userId, Hub hub) {
        rowLevelSecurity.bindUser(userId);
        return build(userId, hub);
    }

    /** The hub that synced most recently; Health Connect when none has (FR-DEV-12). */
    static Hub currentHub(List<HealthSyncState> states) {
        return states.stream()
                .filter(state -> state.getLastSyncedAt() != null)
                .max(Comparator.comparing(HealthSyncState::getLastSyncedAt))
                .flatMap(state -> Hub.ofId(state.getHub()))
                .orElse(Hub.HEALTH_CONNECT);
    }

    /** Switches a type on or off for a hub; null puts it back to the registry's default. */
    @Transactional
    public SyncApi.SyncStatus updateType(UUID userId, Hub hub, String key, SyncApi.UpdateSyncTypeRequest request) {
        rowLevelSecurity.bindUser(userId);
        DataType type = types.find(key)
                .filter(found -> found.readBy(hub))
                .orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such data type"));
        if (Boolean.TRUE.equals(request.enabled()) && !type.importable()) {
            throw problem(HttpStatus.CONFLICT, "This type is never imported.");
        }
        HealthSyncState state = states.findByUserIdAndHubAndRecordType(userId, hub.id(), key)
                .orElseGet(() -> new HealthSyncState(userId, hub, key));
        state.setEnabled(request.enabled());
        states.saveAndFlush(state);
        return build(userId, hub);
    }

    /**
     * Ignores the given types until newer data of each arrives (FR-DEV-07). Only types that are
     * stale now are ignored; the rest are left as they are.
     */
    @Transactional
    public SyncApi.SyncStatus ignoreQuiet(UUID userId, Hub hub, SyncApi.IgnoreQuietTypesRequest request) {
        rowLevelSecurity.bindUser(userId);
        for (String key : new LinkedHashSet<>(request.types())) {
            types.find(key).orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such data type"));
        }
        SyncApi.SyncStatus now = build(userId, hub);
        for (SyncApi.TypeStatus type : now.types()) {
            if (request.types().contains(type.key())
                    && type.health() == TypeHealth.STALE
                    && !type.ignored()
                    && type.lastArrivedAt() != null) {
                HealthSyncState state = states.findByUserIdAndHubAndRecordType(userId, hub.id(), type.key())
                        .orElseGet(() -> new HealthSyncState(userId, hub, type.key()));
                state.ignoreThrough(type.lastArrivedAt());
                states.saveAndFlush(state);
            }
        }
        return build(userId, hub);
    }

    /** Warns about a type again while it's quiet (FR-DEV-07). */
    @Transactional
    public SyncApi.SyncStatus stopIgnoring(UUID userId, Hub hub, String key) {
        rowLevelSecurity.bindUser(userId);
        types.find(key).orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such data type"));
        states.findByUserIdAndHubAndRecordType(userId, hub.id(), key).ifPresent(state -> {
            state.stopIgnoring();
            states.saveAndFlush(state);
        });
        return build(userId, hub);
    }

    /**
     * The keys of the types the user has on in any hub they've used (FR-DEV-12). With no state at
     * all, Health Connect's defaults; a hub they've never used doesn't add its defaults.
     */
    static Set<String> enabledKeysAcrossHubs(HealthConnectTypes types, List<HealthSyncState> states) {
        Map<String, List<HealthSyncState>> byHub =
                states.stream().collect(Collectors.groupingBy(HealthSyncState::getHub));
        if (byHub.isEmpty()) {
            return enabledKeys(types, Hub.HEALTH_CONNECT, List.of());
        }
        Set<String> keys = new LinkedHashSet<>();
        byHub.forEach((hub, hubStates) ->
                Hub.ofId(hub).ifPresent(known -> keys.addAll(enabledKeys(types, known, hubStates))));
        return keys;
    }

    /** The keys of the types the user has on in a hub, from that hub's states. */
    static Set<String> enabledKeys(HealthConnectTypes types, Hub hub, List<HealthSyncState> states) {
        Map<String, HealthSyncState> byType =
                states.stream().collect(Collectors.toMap(HealthSyncState::getRecordType, Function.identity()));
        Set<String> keys = new LinkedHashSet<>();
        for (DataType type : types.readBy(hub)) {
            if (isEnabled(type, byType.get(type.key()))) {
                keys.add(type.key());
            }
        }
        return keys;
    }

    static boolean isEnabled(DataType type, @Nullable HealthSyncState state) {
        if (!type.importable()) {
            return false;
        }
        Boolean chosen = state == null ? null : state.getEnabled();
        return chosen == null ? type.enabledByDefault() : chosen;
    }

    private SyncApi.SyncStatus build(UUID userId, Hub hub) {
        Instant now = clock.instant();
        ZoneId zone = ZoneId.of(profiles.getBound(userId).timezone());
        Map<String, HealthSyncState> byType = states.findByUserIdAndHub(userId, hub.id()).stream()
                .collect(Collectors.toMap(HealthSyncState::getRecordType, Function.identity()));
        Map<String, ExternalRefRepository.TypeCounts> counts =
                refs.countsByType(userId, now.minus(Duration.ofDays(7))).stream()
                        .collect(
                                Collectors.toMap(ExternalRefRepository.TypeCounts::getRecordType, Function.identity()));
        int rawRetention = settings.value(userId, "sync.hrRawRetentionDays").asInt();
        Map<String, ExternalRefRepository.TypeRhythm> rhythms = refs.rhythmByType(userId, RHYTHM_WINDOW_DAYS).stream()
                .collect(Collectors.toMap(ExternalRefRepository.TypeRhythm::getRecordType, Function.identity()));
        Map<String, List<SyncApi.TypeSource>> sources =
                sources(refs.sourcesByType(userId, now.minus(SOURCES_SINCE)), names);

        List<SyncApi.TypeStatus> result = new ArrayList<>();
        List<String> syncedMeasurementTypes = new ArrayList<>();
        for (DataType type : types.readBy(hub)) {
            HealthSyncState state = byType.get(type.key());
            boolean enabled = isEnabled(type, state);
            long count;
            long recent;
            Instant newest;
            if (type.storedAs() == StoredAs.HEART_RATE) {
                // The counts are encrypted (FR-KEY-01), so the days with samples are found here.
                LocalDate weekAgo = LocalDate.ofInstant(now, zone).minusDays(6);
                List<HrDaily> withSamples = heartRateDays.findByUserIdOrderByDateAsc(userId).stream()
                        .filter(day -> day.getSamplesCount() > 0)
                        .toList();
                count = withSamples.size();
                recent = withSamples.stream()
                        .filter(day -> !day.getDate().isBefore(weekAgo))
                        .count();
                newest = heartRateDays.newestSample(userId).orElse(null);
            } else {
                ExternalRefRepository.TypeCounts c = counts.get(type.key());
                count = c == null ? 0 : c.getTotal();
                recent = c == null || c.getRecent() == null ? 0 : c.getRecent();
                newest = c == null ? null : c.getNewest();
            }
            ExternalRefRepository.TypeRhythm rhythm = rhythms.get(type.key());
            @Nullable
            Duration quietAfter = rhythm == null
                    ? quietAfter(type, 0, 0)
                    : quietAfter(
                            type,
                            rhythm.getDays().longValue(),
                            rhythm.getSpanSeconds().longValue());
            TypeHealth health = health(enabled, type.defaultState(), state, count, newest, quietAfter, now);
            boolean ignored = health == TypeHealth.STALE && isIgnored(state, newest);
            if (enabled && count > 0 && type.measurementType() != null) {
                syncedMeasurementTypes.add(type.measurementType());
            }
            result.add(new SyncApi.TypeStatus(
                    type.key(),
                    Objects.requireNonNull(type.nameIn(hub)),
                    type.storedAs(),
                    type.aggregation(),
                    type.defaultState(),
                    enabled,
                    type.importable(),
                    type.claudeSees(),
                    type.storedAs() == StoredAs.HEART_RATE ? Integer.valueOf(rawRetention) : type.retentionDays(),
                    type.unit(),
                    type.measurementType(),
                    health,
                    state == null ? null : state.getLastSyncedAt(),
                    newest,
                    count,
                    recent,
                    state == null ? null : state.getLastError(),
                    state == null ? null : state.getLastErrorAt(),
                    state == null ? null : state.getChangeToken(),
                    ignored,
                    quietAfter == null ? null : Math.toIntExact(quietAfter.toHours()),
                    sources.getOrDefault(type.key(), List.of())));
        }
        Instant lastSynced = byType.values().stream()
                .map(HealthSyncState::getLastSyncedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        return new SyncApi.SyncStatus(
                hub,
                lastSynced,
                types.version(),
                result,
                syncedMeasurementTypes,
                settings.value(userId, "sync.backgroundIntervalMinutes").asInt(),
                settings.value(userId, "sync.historyDays").asInt(),
                rawRetention);
    }

    static TypeHealth health(
            boolean enabled,
            DefaultState defaultState,
            @Nullable HealthSyncState state,
            long count,
            @Nullable Instant newest,
            @Nullable Duration quietAfter,
            Instant now) {
        if (!enabled) {
            return TypeHealth.OFF;
        }
        if (state != null && state.getLastError() != null) {
            return TypeHealth.ERROR;
        }
        if (count == 0 || newest == null) {
            return defaultState == DefaultState.IF_SHARED ? TypeHealth.WAITING : TypeHealth.NO_DATA;
        }
        if (quietAfter != null && newest.isBefore(now.minus(quietAfter))) {
            return TypeHealth.STALE;
        }
        return TypeHealth.OK;
    }

    /**
     * How long without data makes a type stale (FR-DEV-07): the registry's {@code staleAfterHours}
     * where it has one; otherwise learned from the type's rhythm, as {@link #RHYTHM_GAPS} usual gaps
     * between days with data and never under {@link #RHYTHM_FLOOR}. Null, never stale, when there's
     * too little history to learn from.
     *
     * @param days days with data in the window up to the newest record
     * @param spanSeconds from the window's first record to the newest
     */
    static @Nullable Duration quietAfter(DataType type, long days, long spanSeconds) {
        @Nullable Integer fixed = type.staleAfterHours();
        if (fixed != null) {
            return Duration.ofHours(fixed);
        }
        if (days < RHYTHM_MIN_DAYS || spanSeconds <= 0) {
            return null;
        }
        Duration usualGap = Duration.ofSeconds(spanSeconds / (days - 1));
        Duration quiet = usualGap.multipliedBy(RHYTHM_GAPS);
        // Whole hours, rounded up, so the API's figure is the rule.
        long hours = (quiet.toSeconds() + 3599) / 3600;
        quiet = Duration.ofHours(hours);
        return quiet.compareTo(RHYTHM_FLOOR) < 0 ? RHYTHM_FLOOR : quiet;
    }

    /** Ignored while nothing newer than when the user ignored it has arrived. */
    static boolean isIgnored(@Nullable HealthSyncState state, @Nullable Instant newest) {
        @Nullable Instant through = state == null ? null : state.getIgnoredThrough();
        return through != null && newest != null && !newest.isAfter(through);
    }

    /** Each type's devices and apps, newest first. */
    static Map<String, List<SyncApi.TypeSource>> sources(
            List<ExternalRefRepository.TypeSourceRow> rows, SourceNames names) {
        Map<String, List<SyncApi.TypeSource>> byType = new java.util.HashMap<>();
        for (ExternalRefRepository.TypeSourceRow row : rows) {
            byType.computeIfAbsent(row.getRecordType(), k -> new ArrayList<>())
                    .add(new SyncApi.TypeSource(
                            row.getDevice(),
                            row.getApp(),
                            Instant.ofEpochSecond(row.getFirstEpochSeconds().longValue()),
                            Instant.ofEpochSecond(row.getLastEpochSeconds().longValue()),
                            names.of(row.getDevice(), row.getApp())));
        }
        byType.values()
                .forEach(list -> list.sort(
                        Comparator.comparing(SyncApi.TypeSource::lastArrivedAt).reversed()));
        return byType;
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
