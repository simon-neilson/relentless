package app.relentless.metrics;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.targets.StatsTargets;
import app.relentless.context.targets.TargetService;
import app.relentless.metrics.MetricSourceMap.Source;
import app.relentless.metrics.MetricStateRules.Decision;
import app.relentless.metrics.MetricStatesApi.FeedingType;
import app.relentless.metrics.MetricStatesApi.MetricAvailability;
import app.relentless.metrics.MetricStatesApi.MetricCause;
import app.relentless.metrics.MetricStatesApi.MetricStateView;
import app.relentless.metrics.MetricStatesApi.MetricStates;
import app.relentless.settings.SettingsService;
import app.relentless.stats.EstimateCatalog;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.source.DailyValue;
import app.relentless.sync.DataType;
import app.relentless.sync.HealthConnectTypes;
import app.relentless.sync.SourceNames;
import app.relentless.sync.SyncApi;
import app.relentless.sync.SyncStatusService;
import app.relentless.user.ProfileService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Each metric's state for a person (SPEC §4.28): Coming in, Late, No source or Ignored, worked out
 * once from the source map, the metric's own data and where syncing stands, so the phone, the web,
 * goals and the coach all use the same answer.
 */
@Service
public class MetricStateService {

    /** How far back a metric's data is looked for. */
    static final int LOOK_BACK_DAYS = 365;

    /** The most metrics one request asks about. */
    static final int MAX_METRICS = 80;

    /** A figure worked out from others is followed this many steps deep at most. */
    private static final int MAX_DEPTH = 4;

    private final MetricSourceMap map;
    private final Metrics metrics;
    private final SnapshotLoader loader;
    private final SyncStatusService sync;
    private final HealthConnectTypes types;
    private final TargetService targets;
    private final SettingsService settings;
    private final ProfileService profiles;
    private final RowLevelSecurity rowLevelSecurity;
    private final JdbcTemplate jdbc;
    private final SourceNames names;

    MetricStateService(
            MetricSourceMap map,
            Metrics metrics,
            SnapshotLoader loader,
            SyncStatusService sync,
            HealthConnectTypes types,
            TargetService targets,
            SettingsService settings,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            JdbcTemplate jdbc,
            SourceNames names) {
        this.map = map;
        this.metrics = metrics;
        this.loader = loader;
        this.sync = sync;
        this.types = types;
        this.targets = targets;
        this.settings = settings;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.jdbc = jdbc;
        this.names = names;
    }

    /** The states of the given metrics. Metrics the stats service doesn't know are left out. */
    @Transactional(readOnly = true)
    public MetricStates states(UUID userId, List<String> wanted) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        List<MetricStateView> out = new ArrayList<>();
        for (String metric : wanted.stream().distinct().limit(MAX_METRICS).toList()) {
            if (Metrics.isKnown(metric, context.snapshot)) {
                out.add(context.view(metric));
            }
        }
        return context.response(out);
    }

    /**
     * The person's key metrics (FR-MET-05): the source map's, then any other metric an active goal
     * measures, each with its state and whether they marked it I don't track this.
     */
    @Transactional(readOnly = true)
    public MetricStates keyMetrics(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        Set<String> wanted = new LinkedHashSet<>(map.keyMetrics());
        wanted.addAll(context.goalMetrics());
        List<MetricStateView> out = new ArrayList<>();
        for (String metric : wanted) {
            if (Metrics.isKnown(metric, context.snapshot)) {
                out.add(context.view(metric));
            }
        }
        return context.response(out);
    }

    /**
     * Ignores a Late metric until newer data of it arrives (FR-MET-04): its quiet device types are
     * ignored as Sync status ignores them (FR-DEV-07), and the metric itself is ignored through its
     * newest day, which covers a metric that only logging feeds.
     */
    @Transactional
    public MetricStateView ignore(UUID userId, String metric) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        requireKnown(metric, context.snapshot);
        MetricStateView view = context.view(metric);
        if (view.state() != MetricAvailability.LATE || view.lastOn() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Only a metric that has stopped arriving can be ignored");
        }
        List<String> quiet = view.types().stream()
                .filter(t -> t.health() == SyncApi.TypeHealth.STALE && !t.ignored())
                .map(FeedingType::key)
                .toList();
        if (!quiet.isEmpty()) {
            sync.ignoreQuiet(userId, context.status.hub(), new SyncApi.IgnoreQuietTypesRequest(quiet));
        }
        jdbc.update("""
                insert into metric_choice (user_id, metric, ignored_through) values (?, ?, ?)
                on conflict (user_id, metric) do update set ignored_through = excluded.ignored_through,
                                                            updated_at = now()
                """, userId, MetricSourceMap.baseOf(metric), view.lastOn());
        return context(userId).view(metric);
    }

    /** Stops ignoring a metric, and the device types that feed it. */
    @Transactional
    public MetricStateView stopIgnoring(UUID userId, String metric) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        requireKnown(metric, context.snapshot);
        for (FeedingType type : context.view(metric).types()) {
            if (type.ignored()) {
                sync.stopIgnoring(userId, context.status.hub(), type.key());
            }
        }
        jdbc.update(
                "update metric_choice set ignored_through = null, updated_at = now() where user_id = ? and metric = ?",
                userId,
                MetricSourceMap.baseOf(metric));
        return context(userId).view(metric);
    }

    /** Marks a key metric I don't track this, or puts it back (FR-MET-05). */
    @Transactional
    public MetricStateView notTracked(UUID userId, String metric, boolean notTracked) {
        rowLevelSecurity.bindUser(userId);
        Context context = context(userId);
        requireKnown(metric, context.snapshot);
        jdbc.update("""
                insert into metric_choice (user_id, metric, not_tracked) values (?, ?, ?)
                on conflict (user_id, metric) do update set not_tracked = excluded.not_tracked, updated_at = now()
                """, userId, MetricSourceMap.baseOf(metric), notTracked);
        return context(userId).view(metric);
    }

    private static void requireKnown(String metric, Snapshot snapshot) {
        if (!Metrics.isKnown(metric, snapshot)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such metric");
        }
    }

    /**
     * The states of the metrics goals measure (FR-MET-07), from a snapshot already loaded, for callers
     * already inside a transaction bound to the user. By metric; unknown metrics are left out.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, MetricStateView> forGoals(UUID userId, Snapshot snapshot, Collection<String> wanted) {
        Map<String, MetricStateView> out = new HashMap<>();
        if (wanted.isEmpty()) {
            return out;
        }
        Context context = context(userId, snapshot);
        for (String metric : wanted.stream().distinct().limit(MAX_METRICS).toList()) {
            if (Metrics.isKnown(metric, snapshot)) {
                out.put(metric, context.view(metric));
            }
        }
        return out;
    }

    private Context context(UUID userId) {
        return context(userId, loader.load(userId));
    }

    private Context context(UUID userId, Snapshot snapshot) {
        SyncApi.SyncStatus status = sync.statusBound(userId);
        ZoneId zone = ZoneId.of(profiles.getBound(userId).timezone());
        Map<String, Choice> choices = new HashMap<>();
        jdbc.query(
                "select metric, ignored_through, not_tracked from metric_choice where user_id = ?",
                row -> {
                    java.sql.Date through = row.getDate(2);
                    choices.put(
                            row.getString(1),
                            new Choice(through == null ? null : through.toLocalDate(), row.getBoolean(3)));
                },
                userId);
        int gone = settings.value(userId, "metrics.goneAfterDays").asInt();
        return new Context(userId, snapshot, status, zone, choices, gone);
    }

    private record Choice(@Nullable LocalDate ignoredThrough, boolean notTracked) {}

    /** One request's view of the person's data, so each metric is worked out once. */
    private final class Context {

        private final UUID userId;
        private final Snapshot snapshot;
        private final SyncApi.SyncStatus status;
        private final Map<String, SyncApi.TypeStatus> byType;
        private final Map<String, Choice> choices;
        private final int goneAfterDays;
        private final @Nullable LocalDate phoneSyncedOn;
        private final Map<String, Decision> decided = new HashMap<>();
        private final Map<String, Boolean> groupsInUse = new HashMap<>();
        private @Nullable List<String> goalMetrics;

        Context(
                UUID userId,
                Snapshot snapshot,
                SyncApi.SyncStatus status,
                ZoneId zone,
                Map<String, Choice> choices,
                int goneAfterDays) {
            this.userId = userId;
            this.snapshot = snapshot;
            this.status = status;
            this.byType = status.types().stream()
                    .collect(Collectors.toMap(SyncApi.TypeStatus::key, Function.identity(), (a, b) -> a));
            this.choices = choices;
            this.goneAfterDays = goneAfterDays;
            this.phoneSyncedOn =
                    status.lastSyncedAt() == null ? null : LocalDate.ofInstant(status.lastSyncedAt(), zone);
        }

        MetricStates response(List<MetricStateView> states) {
            return new MetricStates(snapshot.today(), status.hub(), status.lastSyncedAt(), states);
        }

        MetricStateView view(String metric) {
            String base = MetricSourceMap.baseOf(metric);
            Source source = map.sourceOf(base);
            Decision decision = decide(base, 0);
            List<FeedingType> feeding = feeding(source);
            Choice choice = choices.get(base);
            List<String> from = inputsOf(base, source);
            List<String> inputs = from.stream()
                    .filter(input -> decide(input, 1).state() != MetricAvailability.COMING_IN)
                    .toList();
            SyncApi.TypeSource last = newestSource(source);
            return new MetricStateView(
                    metric,
                    label(metric),
                    decision.state(),
                    decision.cause(),
                    decision.lastOn(),
                    decision.lateOn(),
                    decision.hiddenOn(),
                    feeding,
                    source.logged(),
                    decision.cause() == MetricCause.INPUTS ? inputs : List.of(),
                    from,
                    last == null ? null : names.device(last.device()),
                    last == null ? null : names.app(last.app()),
                    source.key(),
                    choice != null && choice.notTracked(),
                    MetricStatesApi.min(source),
                    MetricStatesApi.max(source),
                    source.about());
        }

        Decision decide(String metric, int depth) {
            String base = MetricSourceMap.baseOf(metric);
            Decision known = decided.get(base);
            if (known != null) {
                return known;
            }
            Decision decision = decideNew(base, depth);
            decided.put(base, decision);
            return decision;
        }

        private Decision decideNew(String metric, int depth) {
            Source source = map.sourceOf(metric);
            if (source.always()) {
                return Decision.of(MetricAvailability.COMING_IN, null);
            }
            List<String> inputs = inputsOf(metric, source);
            if (!inputs.isEmpty()) {
                if (depth >= MAX_DEPTH) {
                    return Decision.of(MetricAvailability.NO_SOURCE, MetricCause.INPUTS);
                }
                List<MetricAvailability> states = inputs.stream()
                        .map(input -> decide(input, depth + 1).state())
                        .toList();
                boolean needsAny = source.needsAny() && Metrics.estimate(metric).isEmpty();
                MetricAvailability state = MetricStateRules.combine(states, needsAny);
                if (source.group() != null && !groupInUse(source.group())) {
                    return Decision.of(MetricAvailability.NO_SOURCE, MetricCause.NOT_IN_USE);
                }
                return Decision.of(state, state == MetricAvailability.COMING_IN ? null : MetricCause.INPUTS);
            }
            if (source.group() != null) {
                return groupInUse(source.group())
                        ? Decision.of(MetricAvailability.COMING_IN, null)
                        : Decision.of(MetricAvailability.NO_SOURCE, MetricCause.NOT_IN_USE);
            }
            Choice choice = choices.get(metric);
            return MetricStateRules.fed(
                    snapshot.today(),
                    daysWithData(metric, snapshot.today().minusDays(LOOK_BACK_DAYS - 1L)),
                    feeding(source),
                    fixedHours(source),
                    source.logged(),
                    phoneSyncedOn,
                    choice == null ? null : choice.ignoredThrough(),
                    goneAfterDays);
        }

        /** The metrics a figure is worked out from: the source map's, or an estimate's inputs. */
        private List<String> inputsOf(String metric, Source source) {
            Optional<EstimateCatalog.Equation> equation = Metrics.estimate(metric);
            if (equation.isPresent()) {
                Set<String> inputs = new LinkedHashSet<>();
                equation.get().measurementInputs().forEach(key -> inputs.add("measurement." + key));
                if (equation.get().inputs().contains("bmi")) {
                    inputs.add("measurement.weight");
                }
                return List.copyOf(inputs);
            }
            return source.from();
        }

        private List<LocalDate> daysWithData(String metric, LocalDate from) {
            MetricSeries series = metrics.series(metric, snapshot, from, snapshot.today());
            return series.values().stream()
                    .filter(v -> v.value() != 0)
                    .map(DailyValue::date)
                    .distinct()
                    .sorted()
                    .toList();
        }

        private boolean groupInUse(String name) {
            return groupsInUse.computeIfAbsent(name, n -> {
                MetricSourceMap.Group group = map.group(n).orElseThrow();
                int days = settings.value(userId, group.recentSetting()).asInt();
                LocalDate from = snapshot.today().minusDays(Math.max(0, days - 1L));
                if (!daysWithData(group.probe(), from).isEmpty()) {
                    return true;
                }
                return goalMetrics().stream()
                        .anyMatch(m -> n.equals(map.sourceOf(m).group()));
            });
        }

        List<String> goalMetrics() {
            if (goalMetrics == null) {
                goalMetrics = targets.goalsBound(userId, snapshot.today()).stream()
                        .map(goal -> StatsTargets.statsMetric(goal.target().metric()))
                        .flatMap(Optional::stream)
                        .map(MetricSourceMap::baseOf)
                        .distinct()
                        .toList();
            }
            return goalMetrics;
        }

        private List<FeedingType> feeding(Source source) {
            return source.devices().stream()
                    .map(byType::get)
                    .filter(Objects::nonNull)
                    .map(t -> new FeedingType(t.key(), t.health(), t.ignored(), errorCode(t.lastError())))
                    .toList();
        }

        /** The phone's short code for a failed read, never free text: codes are letters and underscores. */
        private static @Nullable String errorCode(@Nullable String error) {
            return error != null && error.matches("[a-z_]{1,40}") ? error : null;
        }

        private @Nullable Integer fixedHours(Source source) {
            return source.devices().stream()
                    .map(types::find)
                    .flatMap(Optional::stream)
                    .map(DataType::staleAfterHours)
                    .filter(Objects::nonNull)
                    .min(Comparator.naturalOrder())
                    .orElse(null);
        }

        private SyncApi.@Nullable TypeSource newestSource(Source source) {
            return source.devices().stream()
                    .map(byType::get)
                    .filter(Objects::nonNull)
                    .flatMap(t -> t.sources().stream())
                    .max(Comparator.comparing(SyncApi.TypeSource::lastArrivedAt))
                    .orElse(null);
        }

        private String label(String metric) {
            return metrics.series(metric, snapshot, snapshot.today(), snapshot.today())
                    .label();
        }
    }
}
