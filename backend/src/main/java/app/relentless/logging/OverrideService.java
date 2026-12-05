package app.relentless.logging;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntryService.ActivityFigures;
import app.relentless.logging.OverridesApi.EffectiveDay;
import app.relentless.logging.OverridesApi.EffectiveValue;
import app.relentless.logging.OverridesApi.OverrideRequest;
import app.relentless.logging.OverridesApi.OverrideResult;
import app.relentless.logging.OverridesApi.OverrideView;
import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Overrides of automatic entries, and the effective values they produce (FR-HIST-04).
 *
 * <p>The effective value of a day's figure is the override if there is one, otherwise the device
 * value, otherwise the logged value. Charts and the engine (M6) read figures through {@link
 * #effective}. Overrides are separate rows that syncing never touches, so they survive re-syncs;
 * removing one brings the device value back. Each change is a changeset that can be undone.
 */
@Service
public class OverrideService {

    static final String TYPE = "override";

    private final OverrideRepository overrides;
    private final EntryService entries;
    private final ChangesetService changesets;
    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final SettingsService settings;
    private final JsonMapper json;
    private final Clock clock;

    OverrideService(
            OverrideRepository overrides,
            EntryService entries,
            ChangesetService changesets,
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            SettingsService settings,
            JsonMapper json,
            Clock clock) {
        this.overrides = overrides;
        this.entries = entries;
        this.changesets = changesets;
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.settings = settings;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public OverrideResult set(UUID userId, OverrideRequest request, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        return setBound(userId, request, meta);
    }

    /** {@link #set} for callers already in a transaction bound to the user, such as Claude's tools. */
    @Transactional(propagation = Propagation.MANDATORY)
    public OverrideResult setBound(UUID userId, OverrideRequest request, ChangeMeta meta) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
        Optional<Changeset> existing = changesets.findByIdempotencyKey(userId, meta.idempotencyKey());
        if (existing.isPresent()) {
            UUID id = changesets.entityIds(userId, existing.get().getId()).getFirst();
            return new OverrideResult(
                    existing.get().getId(),
                    overrides.findByIdAndUserId(id, userId).map(this::view).orElse(null));
        }
        check(userId, request);
        EntryOverride override = overrides.save(new EntryOverride(
                UUID.randomUUID(),
                userId,
                new EntryOverride.State(
                        request.date(),
                        request.metric(),
                        request.mode(),
                        request.mode() == OverrideMode.EXCLUDE ? null : request.value(),
                        request.reason().strip(),
                        request.targetEntryId(),
                        null)));
        Changeset changeset = changesets.open(
                userId,
                meta.origin(),
                meta.description() == null ? describe(request) : meta.description(),
                meta.idempotencyKey(),
                meta.conversationId());
        changesets.record(changeset, TYPE, override.getId(), null, json.valueToTree(override.state()));
        return new OverrideResult(changeset.getId(), view(override));
    }

    /**
     * Excludes a reading within a change that's already open, such as an import whose reading replaces
     * it (FR-BACK-06), so undoing that change brings the reading back too.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void excludeInto(UUID userId, UUID changesetId, LocalDate date, UUID targetEntryId, String reason) {
        OverrideRequest request = new OverrideRequest(
                date, OverrideMetric.MEASUREMENT, OverrideMode.EXCLUDE, null, reason, targetEntryId);
        check(userId, request);
        EntryOverride override = overrides.save(new EntryOverride(
                UUID.randomUUID(),
                userId,
                new EntryOverride.State(
                        date, OverrideMetric.MEASUREMENT, OverrideMode.EXCLUDE, null, reason, targetEntryId, null)));
        changesets.record(
                changesets.loadBound(userId, changesetId),
                TYPE,
                override.getId(),
                null,
                json.valueToTree(override.state()));
    }

    /** Removes an override, bringing the device value back. It can be undone. */
    @Transactional
    public OverrideResult remove(UUID userId, UUID overrideId, ChangeMeta meta) {
        rowLevelSecurity.bindUser(userId);
        EntryOverride override = overrides
                .findByIdAndUserId(overrideId, userId)
                .filter(o -> !o.isDeleted())
                .orElseThrow(() -> Problems.notFound("No such override"));
        var before = json.valueToTree(override.state());
        override.markDeleted(clock.instant().truncatedTo(ChronoUnit.MICROS));
        overrides.flush();
        Changeset changeset = changesets.open(
                userId,
                meta.origin(),
                "Removed an override: " + override.state().reason(),
                meta.idempotencyKey(),
                meta.conversationId());
        changesets.record(changeset, TYPE, overrideId, before, json.valueToTree(override.state()));
        return new OverrideResult(changeset.getId(), null);
    }

    @Transactional(readOnly = true)
    public OverridesApi.OverridesResponse list(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        return new OverridesApi.OverridesResponse(
                overrides.findByUserIdAndDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(userId, from, to).stream()
                        .map(this::view)
                        .toList());
    }

    /** The effective steps and active calories for each day in a range. */
    @Transactional
    public List<EffectiveDay> effective(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        return effectiveBound(userId, from, to);
    }

    /** {@link #effective} for callers bound to the user, such as the engine (M6). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<EffectiveDay> effectiveBound(UUID userId, LocalDate from, LocalDate to) {
        String kcalSource = settings.value(userId, "activity.activeKcalSource").asString();
        // Only the figures, not whole entries: the engine asks for the person's whole history.
        Set<UUID> excluded = overrides.excludedEntryIds(userId);
        Map<LocalDate, List<ActivityFigures>> byDay = entries.activityFiguresBound(userId, from, to).stream()
                .filter(e -> !excluded.contains(e.id()))
                .collect(Collectors.groupingBy(ActivityFigures::occurredOn));
        Map<LocalDate, List<EntryOverride>> overridesByDay =
                overrides.findByUserIdAndDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(userId, from, to).stream()
                        .filter(o -> o.state().targetEntryId() == null)
                        .collect(Collectors.groupingBy(o -> o.state().date()));
        List<EffectiveDay> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            List<ActivityFigures> activity = byDay.getOrDefault(d, List.of());
            List<EntryOverride> dayOverrides = overridesByDay.getOrDefault(d, List.of());
            days.add(new EffectiveDay(
                    d,
                    effectiveValue(
                            activity,
                            e -> e.steps() == null ? null : BigDecimal.valueOf(e.steps()),
                            "deviceWhenAvailable",
                            dayOverrides,
                            OverrideMetric.STEPS),
                    effectiveValue(
                            activity,
                            ActivityFigures::activeKcal,
                            kcalSource,
                            dayOverrides,
                            OverrideMetric.ACTIVE_KCAL)));
        }
        return days;
    }

    /** The entries excluded by overrides, such as a blood-pressure reading taken mid-workout. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Set<UUID> excludedEntryIds(UUID userId) {
        return overrides.excludedEntryIds(userId);
    }

    private static EffectiveValue effectiveValue(
            List<ActivityFigures> activity,
            Function<ActivityFigures, BigDecimal> figure,
            String source,
            List<EntryOverride> dayOverrides,
            OverrideMetric metric) {
        BigDecimal device = sum(activity.stream().filter(e -> e.source().isDevice()), figure);
        // A backfilled estimate stands in for activity nothing recorded (FR-BACK-08): once the
        // device has the day, even synced later, the estimate steps aside rather than counting twice.
        boolean deviceDay = activity.stream().anyMatch(e -> e.source().isDevice());
        BigDecimal logged = sum(
                activity.stream()
                        .filter(e -> !e.source().isDevice())
                        .filter(e -> !deviceDay || e.source() != EntrySource.ESTIMATE),
                figure);
        BigDecimal value = switch (source) {
            case "device" -> device;
            case "logged" -> logged;
            case "highest", "added" -> device == null ? logged : logged == null ? device : device.max(logged);
            default -> device != null ? device : logged;
        };
        boolean overridden = false;
        for (EntryOverride o : dayOverrides) {
            EntryOverride.State s = o.state();
            if (s.metric() != metric) {
                continue;
            }
            overridden = true;
            value = switch (s.mode()) {
                case REPLACE -> s.value();
                case ADD -> (value == null ? BigDecimal.ZERO : value).add(s.value());
                case EXCLUDE -> null;
            };
        }
        return new EffectiveValue(Numbers.plain(value), Numbers.plain(device), Numbers.plain(logged), overridden);
    }

    private static BigDecimal sum(
            java.util.stream.Stream<ActivityFigures> entries, Function<ActivityFigures, BigDecimal> figure) {
        return entries.map(figure)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal::add)
                .orElse(null);
    }

    private void check(UUID userId, OverrideRequest request) {
        if (request.mode() == OverrideMode.EXCLUDE) {
            if (request.value() != null) {
                throw Problems.badRequest("An exclusion has no value.");
            }
        } else if (request.value() == null) {
            throw Problems.badRequest("Say what the value should be.");
        }
        if (request.mode() == OverrideMode.REPLACE && request.value().signum() < 0) {
            throw Problems.badRequest("A replacement can't be negative.");
        }
        if (request.metric() == OverrideMetric.MEASUREMENT
                && (request.mode() != OverrideMode.EXCLUDE || request.targetEntryId() == null)) {
            throw Problems.badRequest("A measurement can only be excluded, and needs the reading's id.");
        }
        if (request.targetEntryId() != null) {
            Entry target = entries.getBound(userId, request.targetEntryId());
            if (!target.occurredOn().equals(request.date())) {
                throw Problems.badRequest("That entry is on another day.");
            }
            if (request.mode() != OverrideMode.EXCLUDE) {
                throw Problems.badRequest("Only an exclusion names an entry.");
            }
        }
    }

    private static String describe(OverrideRequest request) {
        String what = switch (request.metric()) {
            case STEPS -> "steps";
            case ACTIVE_KCAL -> "active calories";
            case MEASUREMENT -> "a reading";
        };
        return switch (request.mode()) {
            case REPLACE -> "Set " + what + " to " + Numbers.plain(request.value()) + " on " + request.date();
            case ADD -> "Added " + Numbers.plain(request.value()) + " " + what + " on " + request.date();
            case EXCLUDE -> "Left out " + what + " on " + request.date();
        };
    }

    OverrideView view(EntryOverride o) {
        EntryOverride.State s = o.state();
        return new OverrideView(
                o.getId(),
                s.date(),
                s.metric(),
                s.mode(),
                Numbers.plain(s.value()),
                s.reason(),
                s.targetEntryId(),
                o.getCreatedAt() == null ? clock.instant() : o.getCreatedAt());
    }
}
