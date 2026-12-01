package app.relentless.stats.source;

import app.relentless.engine.DayStatus;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.logging.DayService;
import app.relentless.logging.OverrideService;
import app.relentless.logging.OverridesApi;
import app.relentless.stats.StatsProperties;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the entries model's tables (M4: {@code food_entry}, {@code activity_entry}, {@code
 * measurement}, {@code measurement_type}) for the engine, as daily totals. Read-only, with plain SQL
 * so the engine depends only on the schema. Runs in the caller's transaction, which is bound to the
 * user, so row-level security applies as well as the {@code user_id} filters.
 *
 * <ul>
 *   <li>Deleted entries are left out. Day status comes from {@link DayService#statuses}, so the
 *       engine and the day view always agree.
 *   <li>Active calories and steps are the effective values from {@link OverrideService} (FR-HIST-04):
 *       device and logged totals with excluded entries left out, and an override, when there is one,
 *       in place of both. {@code activity.activeKcalSource} then picks the device or logged figure,
 *       so the preview can try another source; device steps replace logged steps (FR-DEV-06).
 *   <li>Measurements are always precise (FR-MEAS-03). Readings excluded by an override are left out.
 *       Values stored encrypted (blood pressure) aren't
 *       read here. A definition change starts a new group unless it was marked equivalent
 *       (FR-MEAS-05).
 * </ul>
 */
@Component
public class EntryTables implements DailyEntries {

    static final String DEVICE = "HEALTH_CONNECT";
    static final String WORKOUT = "WORKOUT";

    private final EntityManager entityManager;
    private final DayService days;
    private final OverrideService overrides;
    private final StatsProperties properties;

    EntryTables(EntityManager entityManager, DayService days, OverrideService overrides, StatsProperties properties) {
        this.entityManager = entityManager;
        this.days = days;
        this.overrides = overrides;
        this.properties = properties;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<DayRecord> days(UUID userId, LocalDate from, LocalDate to) {
        Map<LocalDate, Food> food = new TreeMap<>();
        for (Object[] row : rows("""
                select occurred_on, count(*), sum(kcal), sum(protein_g), sum(carbs_g), sum(fat_g),
                       sum(sugar_g), sum(fibre_g), sum(alcohol_std),
                       coalesce(sum(kcal) filter (where provenance = 'PRECISE'), 0),
                       coalesce(sum(kcal) filter (where provenance = 'ESTIMATED'), 0),
                       coalesce(sum(kcal) filter (where provenance = 'RECONSTRUCTED'), 0)
                from {h-schema}food_entry
                where user_id = :user and deleted_at is null and occurred_on between :from and :to
                group by occurred_on
                """, userId, from, to)) {
            food.put(
                    date(row[0]),
                    new Food(
                            count(row[1]),
                            new NutritionTotals(
                                    number(row[2]),
                                    number(row[3]),
                                    number(row[4]),
                                    number(row[5]),
                                    number(row[6]),
                                    number(row[7]),
                                    number(row[8])),
                            new ProvenanceMix(number(row[9]), number(row[10]), number(row[11]))));
        }

        Map<LocalDate, Activity> activity = new TreeMap<>();
        Query activityQuery = entityManager.createNativeQuery("""
                select occurred_on, count(*),
                       sum(active_kcal) filter (where source = :device),
                       sum(active_kcal) filter (where source <> :device),
                       sum(steps) filter (where source = :device),
                       sum(steps) filter (where source <> :device),
                       coalesce(sum(coalesce(active_kcal, 0)) filter (where provenance = 'PRECISE'), 0),
                       coalesce(sum(coalesce(active_kcal, 0)) filter (where provenance = 'ESTIMATED'), 0),
                       coalesce(sum(coalesce(active_kcal, 0)) filter (where provenance = 'RECONSTRUCTED'), 0),
                       count(*) filter (where source = :workout or type in (:workoutTypes)),
                       count(*) filter (where source = :workout or type in (:gymTypes))
                from {h-schema}activity_entry
                where user_id = :user and deleted_at is null and occurred_on between :from and :to
                group by occurred_on
                """);
        activityQuery.setParameter("device", DEVICE);
        activityQuery.setParameter("workout", WORKOUT);
        // An empty list would be invalid SQL; no type is called this.
        activityQuery.setParameter(
                "workoutTypes",
                properties.workoutActivityTypes().isEmpty() ? List.of("-") : properties.workoutActivityTypes());
        activityQuery.setParameter(
                "gymTypes", properties.gymActivityTypes().isEmpty() ? List.of("-") : properties.gymActivityTypes());
        for (Object[] row : rows(activityQuery, userId, from, to)) {
            Double deviceSteps = number(row[4]);
            activity.put(
                    date(row[0]),
                    new Activity(
                            count(row[1]),
                            number(row[2]),
                            number(row[3]),
                            deviceSteps != null ? deviceSteps : number(row[5]),
                            deviceSteps,
                            new ProvenanceMix(number(row[6]), number(row[7]), number(row[8])),
                            count(row[9]),
                            count(row[10])));
        }

        // The watch's own kcal for each logged gym session: the device's day total already holds it,
        // so the combined source counts only what the session's own figure adds (FR-DEV-06).
        Map<LocalDate, Double> watchInLogged = new TreeMap<>();
        Query watchQuery = entityManager.createNativeQuery("""
                select e.id, e.occurred_on, w.watch_kcal
                from {h-schema}activity_entry e
                join {h-schema}workout_session w on w.activity_entry_id = e.id and w.user_id = e.user_id
                where e.user_id = :user and e.deleted_at is null and e.source <> :device
                      and w.watch_kcal is not null and e.occurred_on between :from and :to
                """);
        watchQuery.setParameter("device", DEVICE);
        List<Object[]> watchRows = rows(watchQuery, userId, from, to);
        if (!watchRows.isEmpty()) {
            Set<UUID> excluded = overrides.excludedEntryIds(userId);
            for (Object[] row : watchRows) {
                if (!excluded.contains((UUID) row[0])) {
                    watchInLogged.merge(date(row[1]), ((Number) row[2]).doubleValue(), Double::sum);
                }
            }
        }

        Map<LocalDate, OverridesApi.EffectiveDay> effective = new TreeMap<>();
        for (OverridesApi.EffectiveDay day : overrides.effectiveBound(userId, from, to)) {
            effective.put(day.date(), day);
        }

        List<DayRecord> records = new ArrayList<>();
        Map<LocalDate, app.relentless.logging.DayStatus> statuses = days.statuses(userId, from, to);
        for (Map.Entry<LocalDate, app.relentless.logging.DayStatus> entry : statuses.entrySet()) {
            LocalDate date = entry.getKey();
            Food f = food.get(date);
            Activity a = activity.get(date);
            OverridesApi.EffectiveDay e = effective.get(date);
            boolean overridden =
                    e != null && (e.activeKcal().overridden() || e.steps().overridden());
            if (f == null
                    && a == null
                    && !overridden
                    && entry.getValue() == app.relentless.logging.DayStatus.UNLOGGED) {
                continue;
            }
            Double deviceKcal = a == null ? null : a.deviceKcal();
            Double loggedKcal = a == null ? null : a.loggedKcal();
            Double steps = a == null ? null : a.steps();
            // Only the device's steps (or steps set by hand) become calories: a logged activity's
            // steps come with its own kcal, as a backfilled day's do.
            Double burnSteps = a == null ? null : a.deviceSteps();
            boolean kcalOverridden = false;
            if (e != null) {
                OverridesApi.EffectiveValue kcal = e.activeKcal();
                kcalOverridden = kcal.overridden();
                if (kcal.overridden()) {
                    // The override is the figure, whichever source the engine uses.
                    deviceKcal = number(kcal.value());
                    loggedKcal = number(kcal.value());
                } else {
                    deviceKcal = number(kcal.device());
                    loggedKcal = number(kcal.logged());
                }
                steps = number(e.steps().value());
                burnSteps = e.steps().overridden() ? steps : number(e.steps().device());
            }
            records.add(new DayRecord(
                    date,
                    DayStatus.valueOf(entry.getValue().name()),
                    (f == null ? 0 : f.count()) + (a == null ? 0 : a.count()),
                    f == null ? null : f.totals(),
                    f == null ? ProvenanceMix.NONE : f.mix(),
                    loggedKcal,
                    deviceKcal,
                    a == null ? ProvenanceMix.NONE : a.mix(),
                    steps,
                    a == null ? 0 : a.workouts(),
                    watchInLogged.getOrDefault(date, 0.0),
                    kcalOverridden,
                    burnSteps,
                    a == null ? 0 : a.gymSessions()));
        }
        return records;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<MeasurementReading> measurements(UUID userId, String typeKey, LocalDate from, LocalDate to) {
        List<Object[]> versions = rows(entityManager.createNativeQuery("""
                        select v.version, v.equivalent_to_previous
                        from {h-schema}measurement_type_version v join {h-schema}measurement_type t on t.id = v.type_id
                        where t.user_id = :user and t.key = :key
                        order by v.version
                        """), userId, typeKey);
        Map<Integer, Integer> groups = new TreeMap<>();
        int group = 0;
        for (Object[] version : versions) {
            int number = ((Number) version[0]).intValue();
            if (number > 1 && !Boolean.TRUE.equals(version[1])) {
                group++;
            }
            groups.put(number, group);
        }

        Query query = entityManager.createNativeQuery("""
                select m.occurred_on, m.occurred_at, m.value_num, m.value_num2, m.definition_version, m.source, m.id
                from {h-schema}measurement m join {h-schema}measurement_type t on t.id = m.type_id
                where m.user_id = :user and t.key = :key and m.deleted_at is null
                  and not m.value_encrypted and m.value_num is not null
                  and m.occurred_on between :from and :to
                order by m.occurred_on, m.occurred_at nulls last, m.created_at
                """);
        query.setParameter("key", typeKey);
        // A reading excluded by an override, such as blood pressure taken mid-workout, isn't used.
        java.util.Set<UUID> excluded = overrides.excludedEntryIds(userId);
        List<MeasurementReading> readings = new ArrayList<>();
        for (Object[] row : rows(query, userId, from, to)) {
            if (excluded.contains(uuid(row[6]))) {
                continue;
            }
            int version = ((Number) row[4]).intValue();
            readings.add(new MeasurementReading(
                    date(row[0]),
                    instant(row[1]),
                    number(row[2]),
                    number(row[3]),
                    groups.getOrDefault(version, version - 1),
                    Provenance.PRECISE,
                    row[5].toString().toLowerCase(java.util.Locale.ROOT),
                    false));
        }
        return readings;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<LocalDate> earliestDate(UUID userId) {
        Query query = entityManager.createNativeQuery("""
                select min(d) from (
                    select min(occurred_on) d from {h-schema}food_entry where user_id = :user and deleted_at is null
                    union all
                    select min(occurred_on) from {h-schema}activity_entry where user_id = :user and deleted_at is null
                    union all
                    select min(occurred_on) from {h-schema}measurement where user_id = :user and deleted_at is null
                ) firsts
                """);
        query.setParameter("user", userId);
        Object first = query.getSingleResult();
        return Optional.ofNullable(first).map(EntryTables::date);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<String> measurementUnit(UUID userId, String typeKey) {
        Query query = entityManager.createNativeQuery(
                "select unit from {h-schema}measurement_type where user_id = :user and key = :key");
        query.setParameter("user", userId);
        query.setParameter("key", typeKey);
        List<?> units = query.getResultList();
        return units.isEmpty() ? Optional.empty() : Optional.of(units.getFirst().toString());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public DayItems items(UUID userId, LocalDate date) {
        List<DayItems.FoodItem> food = new ArrayList<>();
        for (Object[] row : rows("""
                select description, meal_slot, occurred_at, kcal, protein_g, carbs_g, fat_g, alcohol_std
                from {h-schema}food_entry
                where user_id = :user and deleted_at is null and occurred_on between :from and :to
                order by occurred_at nulls last, created_at
                """, userId, date, date)) {
            food.add(new DayItems.FoodItem(
                    row[0].toString(),
                    row[1].toString(),
                    instant(row[2]),
                    number(row[3]),
                    number(row[4]),
                    number(row[5]),
                    number(row[6]),
                    number(row[7])));
        }

        Set<UUID> excluded = overrides.excludedEntryIds(userId);
        List<DayItems.ActivityItem> activities = new ArrayList<>();
        // A gym session's entry carries the larger of the watch's and the coach's figure; both are
        // on the session (FR-TRN-14).
        for (Object[] row : rows("""
                select e.id, e.description, e.source, e.type, e.occurred_at, e.active_kcal, e.steps,
                       e.duration_min, w.watch_kcal, w.coach_kcal, w.kcal_source
                from {h-schema}activity_entry e
                left join {h-schema}workout_session w on w.activity_entry_id = e.id and w.user_id = e.user_id
                where e.user_id = :user and e.deleted_at is null and e.occurred_on between :from and :to
                order by e.occurred_at nulls last, e.created_at
                """, userId, date, date)) {
            if (excluded.contains(uuid(row[0]))) {
                continue;
            }
            activities.add(new DayItems.ActivityItem(
                    row[1].toString(),
                    row[2].toString(),
                    row[3].toString(),
                    instant(row[4]),
                    number(row[5]),
                    row[6] == null ? null : count(row[6]),
                    number(row[7]),
                    number(row[8]),
                    number(row[9]),
                    row[10] == null ? null : row[10].toString()));
        }
        return new DayItems(food, activities);
    }

    private List<Object[]> rows(String sql, UUID userId, LocalDate from, LocalDate to) {
        return rows(entityManager.createNativeQuery(sql), userId, from, to);
    }

    private static List<Object[]> rows(Query query, UUID userId, LocalDate from, LocalDate to) {
        query.setParameter("from", from);
        query.setParameter("to", to);
        query.setParameter("user", userId);
        return results(query);
    }

    private static List<Object[]> rows(Query query, UUID userId, String key) {
        query.setParameter("user", userId);
        query.setParameter("key", key);
        return results(query);
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> results(Query query) {
        return (List<Object[]>) query.getResultList();
    }

    private static LocalDate date(Object value) {
        return value instanceof Date sql ? sql.toLocalDate() : (LocalDate) value;
    }

    private static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof OffsetDateTime offset) {
            return offset.toInstant();
        }
        return (Instant) value;
    }

    private static Double number(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof BigDecimal decimal ? decimal.doubleValue() : ((Number) value).doubleValue();
    }

    private static UUID uuid(Object value) {
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }

    private static int count(Object value) {
        return ((Number) value).intValue();
    }

    private record Food(int count, NutritionTotals totals, ProvenanceMix mix) {}

    private record Activity(
            int count,
            Double deviceKcal,
            Double loggedKcal,
            Double steps,
            Double deviceSteps,
            ProvenanceMix mix,
            int workouts,
            int gymSessions) {}
}
