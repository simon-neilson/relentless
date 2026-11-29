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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Where syncing stands for each data type (FR-DEV-07), and switching types on and off (FR-DEV-02).
 *
 * <p>A type's health is one of: off; an error from its last read; waiting (on if shared, and nothing
 * has arrived, so it isn't counted as missing); no data; stale (it usually arrives, by the
 * registry's {@code staleAfterHours}, and hasn't lately, for example when the watch hasn't synced to
 * the phone); or OK.
 */
@Service
public class SyncStatusService {

    private final HealthConnectTypes types;
    private final HealthSyncStateRepository states;
    private final ExternalRefRepository refs;
    private final HrDailyRepository heartRateDays;
    private final SettingsService settings;
    private final ProfileService profiles;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;

    SyncStatusService(
            HealthConnectTypes types,
            HealthSyncStateRepository states,
            ExternalRefRepository refs,
            HrDailyRepository heartRateDays,
            SettingsService settings,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            Clock clock) {
        this.types = types;
        this.states = states;
        this.refs = refs;
        this.heartRateDays = heartRateDays;
        this.settings = settings;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SyncApi.SyncStatus status(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return build(userId);
    }

    /** Switches a type on or off; null puts it back to the registry's default. */
    @Transactional
    public SyncApi.SyncStatus updateType(UUID userId, String key, SyncApi.UpdateSyncTypeRequest request) {
        rowLevelSecurity.bindUser(userId);
        DataType type = types.find(key).orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "No such data type"));
        if (Boolean.TRUE.equals(request.enabled()) && !type.importable()) {
            throw problem(HttpStatus.CONFLICT, "This type is never imported.");
        }
        HealthSyncState state =
                states.findByUserIdAndRecordType(userId, key).orElseGet(() -> new HealthSyncState(userId, key));
        state.setEnabled(request.enabled());
        states.saveAndFlush(state);
        return build(userId);
    }

    /** The keys of the types the user has on. */
    static Set<String> enabledKeys(HealthConnectTypes types, List<HealthSyncState> states) {
        Map<String, HealthSyncState> byType =
                states.stream().collect(Collectors.toMap(HealthSyncState::getRecordType, Function.identity()));
        Set<String> keys = new LinkedHashSet<>();
        for (DataType type : types.all()) {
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

    private SyncApi.SyncStatus build(UUID userId) {
        Instant now = clock.instant();
        ZoneId zone = ZoneId.of(profiles.get(userId).timezone());
        Map<String, HealthSyncState> byType = states.findByUserId(userId).stream()
                .collect(Collectors.toMap(HealthSyncState::getRecordType, Function.identity()));
        Map<String, ExternalRefRepository.TypeCounts> counts =
                refs.countsByType(userId, now.minus(Duration.ofDays(7))).stream()
                        .collect(
                                Collectors.toMap(ExternalRefRepository.TypeCounts::getRecordType, Function.identity()));
        int rawRetention = settings.value(userId, "sync.hrRawRetentionDays").asInt();

        List<SyncApi.TypeStatus> result = new ArrayList<>();
        List<String> syncedMeasurementTypes = new ArrayList<>();
        for (DataType type : types.all()) {
            HealthSyncState state = byType.get(type.key());
            boolean enabled = isEnabled(type, state);
            long count;
            long recent;
            Instant newest;
            if (type.storedAs() == StoredAs.HEART_RATE) {
                count = heartRateDays.countByUserIdAndSamplesCountGreaterThan(userId, 0);
                recent = heartRateDays.countByUserIdAndSamplesCountGreaterThanAndDateGreaterThanEqual(
                        userId, 0, LocalDate.ofInstant(now, zone).minusDays(6));
                newest = heartRateDays.newestSample(userId).orElse(null);
            } else {
                ExternalRefRepository.TypeCounts c = counts.get(type.key());
                count = c == null ? 0 : c.getTotal();
                recent = c == null || c.getRecent() == null ? 0 : c.getRecent();
                newest = c == null ? null : c.getNewest();
            }
            TypeHealth health = health(type, enabled, state, count, newest, now);
            if (enabled && count > 0 && type.measurementType() != null) {
                syncedMeasurementTypes.add(type.measurementType());
            }
            result.add(new SyncApi.TypeStatus(
                    type.key(),
                    type.record(),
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
                    state == null ? null : state.getChangeToken()));
        }
        Instant lastSynced = byType.values().stream()
                .map(HealthSyncState::getLastSyncedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        return new SyncApi.SyncStatus(
                lastSynced,
                types.version(),
                result,
                syncedMeasurementTypes,
                settings.value(userId, "sync.backgroundIntervalMinutes").asInt(),
                settings.value(userId, "sync.historyDays").asInt(),
                rawRetention);
    }

    static TypeHealth health(
            DataType type,
            boolean enabled,
            @Nullable HealthSyncState state,
            long count,
            @Nullable Instant newest,
            Instant now) {
        if (!enabled) {
            return TypeHealth.OFF;
        }
        if (state != null && state.getLastError() != null) {
            return TypeHealth.ERROR;
        }
        if (count == 0 || newest == null) {
            return type.defaultState() == DefaultState.IF_SHARED ? TypeHealth.WAITING : TypeHealth.NO_DATA;
        }
        Integer staleAfter = type.staleAfterHours();
        if (staleAfter != null && newest.isBefore(now.minus(Duration.ofHours(staleAfter)))) {
            return TypeHealth.STALE;
        }
        return TypeHealth.OK;
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
