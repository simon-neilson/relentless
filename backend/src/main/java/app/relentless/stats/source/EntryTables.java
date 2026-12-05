package app.relentless.stats.source;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.TransactionMemo;
import app.relentless.engine.DayStatus;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.logging.DayService;
import app.relentless.logging.OverrideService;
import app.relentless.logging.OverridesApi;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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

    /** The sources a phone's health hub writes (EntrySource#isDevice): Health Connect and Apple Health. */
    static final List<String> DEVICES = List.of("HEALTH_CONNECT", "APPLE_HEALTH");

    /** A connected source's session (SPEC §4.21): minutes only, never a burn or steps. */
    static final String SOURCE = "SOURCE";

    static final String WORKOUT = "WORKOUT";
    static final String DEVICE_DAY = "device_day";

    private final EntityManager entityManager;
    private final SealedValues sealed;
    private final DayService days;
    private final OverrideService overrides;
    private final SessionRegistryService registries;
    private final DaySummaries summaries;

    EntryTables(
            EntityManager entityManager,
            DayService days,
            OverrideService overrides,
            SessionRegistryService registries,
            SealedValues sealed,
            DaySummaries summaries) {
        this.entityManager = entityManager;
        this.summaries = summaries;
        this.sealed = sealed;
        this.days = days;
        this.overrides = overrides;
        this.registries = registries;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SessionRegistry sessionRegistry(UUID userId) {
        return registries.registry(userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<DayRecord> days(UUID userId, LocalDate from, LocalDate to) {
        // A preview loads the snapshot again with other parameters, but the days don't depend on them.
        return TransactionMemo.get(List.of("days", userId, from, to), () -> {
            Map<LocalDate, DayContent> contents = summaries.contents(userId, from, to, this::contents);
            List<DayRecord> records = new ArrayList<>();
            Map<LocalDate, app.relentless.logging.DayStatus> statuses = days.statuses(userId, from, to);
            Set<LocalDate> closedByHand = days.closedByHand(userId, from, to);
            for (Map.Entry<LocalDate, app.relentless.logging.DayStatus> entry : statuses.entrySet()) {
                DayContent content = contents.get(entry.getKey());
                if (content == null && entry.getValue() == app.relentless.logging.DayStatus.UNLOGGED) {
                    continue;
                }
                records.add((content == null ? DayContent.EMPTY : content)
                        .record(
                                entry.getKey(),
                                DayStatus.valueOf(entry.getValue().name()),
                                closedByHand.contains(entry.getKey())));
            }
            return List.copyOf(records);
        });
    }

    /**
     * Each day's figures from its entries, for the days in a range that have any food, activity or
     * override; a day with none is left out. Reads every entry in the range: {@link DaySummaries}
     * asks only for the days it has no figures for.
     */
    Map<LocalDate, DayContent> contents(UUID userId, LocalDate from, LocalDate to) {
        // Values are read row by row and added up here rather than in SQL, because they are to be
        // stored encrypted with the person's own key, which the database can't add up (FR-KEY-01).
        Map<LocalDate, Food> food = food(userId, from, to);
        Map<LocalDate, Activity> activity = activity(userId, from, to);
        Map<LocalDate, Double> watchInLogged = watchInLogged(userId, from, to);

        SessionRegistry registry = registries.registry(userId);
        Map<LocalDate, MovementParts> movement = movement(userId, registry, from, to);
        Map<LocalDate, SessionParts> sessions = sessions(userId, registry, from, to);

        Map<LocalDate, OverridesApi.EffectiveDay> effective = new TreeMap<>();
        for (OverridesApi.EffectiveDay day : overrides.effectiveBound(userId, from, to)) {
            effective.put(day.date(), day);
        }

        Map<LocalDate, DayContent> contents = new TreeMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            Food f = food.get(date);
            Activity a = activity.get(date);
            OverridesApi.EffectiveDay e = effective.get(date);
            boolean overridden =
                    e != null && (e.activeKcal().overridden() || e.steps().overridden());
            if (f == null && a == null && !overridden) {
                // Nothing on the day: a day the person opened or closed reads as DayContent.EMPTY.
                continue;
            }
            Burn burn = burn(a, e);
            contents.put(
                    date,
                    new DayContent(
                            (f == null ? 0 : f.count()) + (a == null ? 0 : a.count()),
                            f == null ? null : f.totals(),
                            f == null ? ProvenanceMix.NONE : f.mix(),
                            burn.loggedKcal(),
                            burn.deviceKcal(),
                            a == null ? ProvenanceMix.NONE : counted(a.mix(), sessions.get(date)),
                            burn.steps(),
                            watchInLogged.getOrDefault(date, 0.0),
                            burn.kcalOverridden(),
                            burn.burnSteps(),
                            movement.getOrDefault(date, new MovementParts())
                                    .build(
                                            a == null
                                                    ? null
                                                    : sessions.getOrDefault(date, new SessionParts())
                                                            .build())));
        }
        return contents;
    }

    /** Each day's food totals and mix, for the days with food. */
    private Map<LocalDate, Food> food(UUID userId, LocalDate from, LocalDate to) {
        Map<LocalDate, FoodDay> days = new TreeMap<>();
        for (Object[] row : rows("""
                select occurred_on, kcal, protein_g, carbs_g, fat_g, sugar_g, fibre_g, alcohol_std, provenance,
                       meal_slot
                from {h-schema}food_entry
                where user_id = :user and deleted_at is null and occurred_on between :from and :to
                """, userId, from, to)) {
            openDecimals(userId, "food_entry", row, 1, FOOD_VALUES);
            days.computeIfAbsent(date(row[0]), d -> new FoodDay()).add(row);
        }
        Map<LocalDate, Food> food = new TreeMap<>();
        days.forEach((date, day) -> food.put(date, day.build()));
        return food;
    }

    /** Each day's activity figures, for the days with activity. */
    private Map<LocalDate, Activity> activity(UUID userId, LocalDate from, LocalDate to) {
        Map<LocalDate, ActivityDay> days = new TreeMap<>();
        for (Object[] row : rows("""
                select occurred_on, active_kcal, steps, source, provenance
                from {h-schema}activity_entry
                where user_id = :user and deleted_at is null and occurred_on between :from and :to
                """, userId, from, to)) {
            openDecimals(userId, "activity_entry", row, 1, List.of("active_kcal", "steps"));
            days.computeIfAbsent(date(row[0]), d -> new ActivityDay()).add(row);
        }
        Map<LocalDate, Activity> activity = new TreeMap<>();
        days.forEach((date, day) -> activity.put(date, day.build()));
        return activity;
    }

    /**
     * The watch's own kcal for each logged gym session: the device's day total already holds it,
     * kept on the record for reference (FR-DEV-06).
     */
    private Map<LocalDate, Double> watchInLogged(UUID userId, LocalDate from, LocalDate to) {
        Map<LocalDate, Double> watchInLogged = new TreeMap<>();
        Query watchQuery = entityManager.createNativeQuery("""
                select e.id, e.occurred_on, w.watch_kcal
                from {h-schema}activity_entry e
                join {h-schema}workout_session w on w.activity_entry_id = e.id and w.user_id = e.user_id
                where e.user_id = :user and e.deleted_at is null and e.source not in (:devices)
                      and w.watch_kcal is not null and e.occurred_on between :from and :to
                """);
        watchQuery.setParameter("devices", DEVICES);
        List<Object[]> watchRows = rows(watchQuery, userId, from, to);
        if (watchRows.isEmpty()) {
            return watchInLogged;
        }
        Set<UUID> excluded = overrides.excludedEntryIds(userId);
        for (Object[] row : watchRows) {
            if (!excluded.contains((UUID) row[0])) {
                Integer watchKcal = sealed.integer(userId, "workout_session.watch_kcal", row[2]);
                watchInLogged.merge(date(row[1]), watchKcal.doubleValue(), Double::sum);
            }
        }
        return watchInLogged;
    }

    /** A day's burn figures, from its activity and any override of them. */
    private record Burn(Double loggedKcal, Double deviceKcal, Double steps, Double burnSteps, boolean kcalOverridden) {}

    private static Burn burn(Activity a, OverridesApi.EffectiveDay e) {
        if (e == null) {
            // Only the device's steps (or steps set by hand) become calories: a logged activity's
            // steps come with its own kcal, as a backfilled day's do.
            return a == null
                    ? new Burn(null, null, null, null, false)
                    : new Burn(a.loggedKcal(), a.deviceKcal(), a.steps(), a.deviceSteps(), false);
        }
        OverridesApi.EffectiveValue kcal = e.activeKcal();
        Double steps = number(e.steps().value());
        Double burnSteps = e.steps().overridden() ? steps : number(e.steps().device());
        if (kcal.overridden()) {
            // The override is the figure, whichever source the engine uses.
            Double value = number(kcal.value());
            return new Burn(value, value, steps, burnSteps, true);
        }
        return new Burn(number(kcal.logged()), number(kcal.device()), steps, burnSteps, false);
    }

    /**
     * What each day's steps burn is worked out from beyond the steps (§5.4): the devices' distance
     * and floors. Also the burn of workouts a device recorded on its own, and of logged workouts:
     * sessions whose type counts as exercise. Entries deleted or excluded by an override are left out.
     */
    private Map<LocalDate, MovementParts> movement(
            UUID userId, SessionRegistry registry, LocalDate from, LocalDate to) {
        Map<LocalDate, MovementParts> days = new TreeMap<>();
        Set<UUID> excluded = overrides.excludedEntryIds(userId);

        Query totals = entityManager.createNativeQuery("""
                select id, occurred_on, distance_km, assumptions, type
                from {h-schema}activity_entry
                where user_id = :user and deleted_at is null and source in (:devices)
                      and occurred_on between :from and :to
                """);
        totals.setParameter("devices", DEVICES);
        for (Object[] row : rows(totals, userId, from, to)) {
            if (excluded.contains(uuid(row[0])) || !DEVICE_DAY.equals(activityType(userId, row[4]))) {
                continue;
            }
            MovementParts day = days.computeIfAbsent(date(row[1]), d -> new MovementParts());
            day.distanceKm = sum(day.distanceKm, number(sealed.decimal(userId, "activity_entry.distance_km", row[2])));
            List<String> notes = sealed.strings(userId, "activity_entry.assumptions", row[3]);
            Double floors = floors(notes == null ? null : String.join("|", notes));
            day.floors = sum(day.floors, floors);
        }

        // Workouts a device recorded on its own: their full burn as the device measured it, kept on
        // its record (the total where the device gave one, else its active kcal).
        Query workouts = entityManager.createNativeQuery("""
                select e.id, e.occurred_on, r.total_kcal, e.type, e.session_type_id, r.active_kcal
                from {h-schema}activity_entry e
                join {h-schema}external_ref r on r.entity_id = e.id and r.user_id = e.user_id
                     and r.link = 'own' and r.entity_type = 'activity_entry'
                where e.user_id = :user and e.deleted_at is null and e.source in (:devices)
                      and e.occurred_on between :from and :to
                """);
        workouts.setParameter("devices", DEVICES);
        for (Object[] row : rows(workouts, userId, from, to)) {
            row[2] = recordKcal(userId, row[2], row[5]);
            String type = activityType(userId, row[3]);
            if (excluded.contains(uuid(row[0])) || DEVICE_DAY.equals(type)) {
                continue;
            }
            Optional<SessionRegistry.Type> session = registry.resolve(uuidOrNull(row[4]), type, true, false);
            if (session.isPresent() && !session.get().burns()) {
                // A session whose type burns no energy adds nothing to the day's burn (FR-TRN-41).
                continue;
            }
            MovementParts day = days.computeIfAbsent(date(row[1]), d -> new MovementParts());
            day.deviceWorkoutsKcal = sum(day.deviceWorkoutsKcal, number(row[2]));
            if (session.isPresent()) {
                day.deviceSessionsKcal = sum(day.deviceSessionsKcal, number(row[2]));
            }
        }

        // Logged workouts: sessions whose type counts as exercise and burns energy, from Train or
        // typed. The rest of the logged activity is other activity.
        Query logged = entityManager.createNativeQuery("""
                select id, occurred_on, active_kcal, source, type, session_type_id
                from {h-schema}activity_entry
                where user_id = :user and deleted_at is null and source not in (:devices) and active_kcal is not null
                      and occurred_on between :from and :to
                """);
        logged.setParameter("devices", DEVICES);
        for (Object[] row : rows(logged, userId, from, to)) {
            if (excluded.contains(uuid(row[0]))) {
                continue;
            }
            boolean workout = registry.resolve(
                            uuidOrNull(row[5]), activityType(userId, row[4]), false, WORKOUT.equals(row[3].toString()))
                    .map(t -> t.countsAsExercise() && t.burns())
                    .orElse(false);
            if (!workout) {
                continue;
            }
            MovementParts day = days.computeIfAbsent(date(row[1]), d -> new MovementParts());
            day.loggedWorkoutsKcal =
                    sum(day.loggedWorkoutsKcal, number(sealed.decimal(userId, "activity_entry.active_kcal", row[2])));
        }

        return days;
    }

    /**
     * A device workout's burn as its record keeps it, encrypted (SPEC FR-KEY-01): the total where
     * the device gave one, else its active kcal.
     */
    private BigDecimal recordKcal(UUID userId, Object total, Object active) {
        BigDecimal kcal = sealed.decimal(userId, "external_ref.total_kcal", total);
        return kcal != null ? kcal : sealed.decimal(userId, "external_ref.active_kcal", active);
    }

    private static final String FLOORS = "Floors climbed ";

    /** Floors climbed, from a device day's notes ("Floors climbed 12"), or null. */
    static Double floors(String notes) {
        if (notes == null) {
            return null;
        }
        int at = notes.indexOf(FLOORS);
        if (at < 0) {
            return null;
        }
        int start = at + FLOORS.length();
        int end = start;
        while (end < notes.length() && (Character.isDigit(notes.charAt(end)) || notes.charAt(end) == '.')) {
            end++;
        }
        try {
            return end == start ? null : Double.valueOf(notes.substring(start, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double sum(Double a, Double b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + b;
    }

    /** A day's movement, gathered. */
    private static final class MovementParts {
        Double distanceKm;
        Double floors;
        Double deviceWorkoutsKcal;
        Double deviceSessionsKcal;
        Double loggedWorkoutsKcal;

        Movement build(Sessions sessions) {
            return new Movement(
                    distanceKm,
                    floors,
                    deviceWorkoutsKcal,
                    loggedWorkoutsKcal,
                    sessions,
                    sum(deviceSessionsKcal, loggedWorkoutsKcal));
        }
    }

    /**
     * Each day's sessions by the person's session types (FR-TRN-39, FR-ACT-06), and the active
     * minutes: those of sessions that count as exercise, and of what a hub sends that isn't a session
     * but still counts, such as its walks. Entries deleted or excluded by an override are left out.
     */
    private Map<LocalDate, SessionParts> sessions(UUID userId, SessionRegistry registry, LocalDate from, LocalDate to) {
        Query query = entityManager.createNativeQuery("""
                select id, occurred_on, source, type, duration_min, distance_km, session_type_id, active_kcal,
                       provenance
                from {h-schema}activity_entry
                where user_id = :user and deleted_at is null
                      and occurred_on between :from and :to
                order by occurred_on, occurred_at nulls last, created_at
                """);
        List<Object[]> rows = rows(query, userId, from, to);
        if (rows.isEmpty()) {
            return Map.of();
        }
        Set<UUID> excluded = overrides.excludedEntryIds(userId);
        Map<LocalDate, SessionParts> days = new TreeMap<>();
        for (Object[] row : rows) {
            String type = activityType(userId, row[3]);
            if (excluded.contains(uuid(row[0])) || DEVICE_DAY.equals(type)) {
                continue;
            }
            String source = row[2].toString();
            openDecimals(userId, "activity_entry", row, 4, List.of("duration_min", "distance_km"));
            row[7] = sealed.decimal(userId, "activity_entry.active_kcal", row[7]);
            Double minutes = number(row[4]);
            Double km = number(row[5]);
            SessionParts day = days.computeIfAbsent(date(row[1]), d -> new SessionParts());
            boolean device = isDevice(source);
            Optional<SessionRegistry.Type> session =
                    registry.resolve(uuidOrNull(row[6]), type, device, WORKOUT.equals(source));
            // A connected source recorded time, not movement, so its minutes are never active ones.
            if (!SOURCE.equals(source) && registry.activeMinutes(session, type, device) && minutes != null) {
                day.activeMinutes += minutes;
            }
            session.ifPresent(
                    t -> day.byType.merge(t.key(), Sessions.Tally.NONE.plus(minutes, km), Sessions.Tally::plus));
            Double kcal = number(row[7]);
            if (session.isPresent() && !session.get().burns() && kcal != null && kcal > 0) {
                day.unburned = day.unburned.plus(ProvenanceMix.of(Provenance.valueOf(row[8].toString()), kcal));
            }
        }
        return days;
    }

    /** A day's activity mix without the calories of sessions that burn no energy (FR-TRN-41). */
    private static ProvenanceMix counted(ProvenanceMix mix, SessionParts sessions) {
        if (sessions == null || sessions.unburned.equals(ProvenanceMix.NONE)) {
            return mix;
        }
        ProvenanceMix u = sessions.unburned;
        return new ProvenanceMix(
                Math.max(0, mix.precise() - u.precise()),
                Math.max(0, mix.estimated() - u.estimated()),
                Math.max(0, mix.reconstructed() - u.reconstructed()));
    }

    /** A day's sessions, gathered. */
    private static final class SessionParts {
        double activeMinutes;
        final Map<String, Sessions.Tally> byType = new TreeMap<>();
        /** The calories entries hold for sessions that burn no energy, which don't count. */
        ProvenanceMix unburned = ProvenanceMix.NONE;

        Sessions build() {
            return new Sessions(activeMinutes, byType);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<HourlySteps> hourlySteps(UUID userId, LocalDate from, LocalDate to, ZoneId zone) {
        List<Object[]> hours = rows("""
                select date, hours
                from {h-schema}steps_by_hour
                where user_id = :user and date between :from and :to
                order by date
                """, userId, from, to);
        if (hours.isEmpty()) {
            return List.of();
        }
        // Each night's main sleep, the longest that ended on the day, so a nap doesn't count as the
        // night. The night after the range's last day gives that day's bedtime.
        Map<LocalDate, Object[]> nights = new TreeMap<>();
        for (Object[] row : rows("""
                select occurred_on, start_at, end_at
                from {h-schema}sleep_session
                where user_id = :user and occurred_on between :from and :to
                order by occurred_on, end_at - start_at desc
                """, userId, from, to.plusDays(1))) {
            nights.putIfAbsent(date(row[0]), row);
        }
        List<HourlySteps> days = new ArrayList<>();
        for (Object[] row : hours) {
            LocalDate date = date(row[0]);
            Integer wake = null;
            Object[] night = nights.get(date);
            if (night != null) {
                java.time.ZonedDateTime end = instant(night[2]).atZone(zone);
                if (end.toLocalDate().equals(date)) {
                    wake = roundedHour(end.toLocalTime());
                }
            }
            Integer bed = null;
            Object[] next = nights.get(date.plusDays(1));
            if (next != null) {
                java.time.ZonedDateTime start = instant(next[1]).atZone(zone);
                if (start.toLocalDate().equals(date)) {
                    bed = roundedHour(start.toLocalTime());
                } else if (start.toLocalDate().isAfter(date)) {
                    bed = 24;
                }
            }
            String json = sealed.text(userId, "steps_by_hour.hours", row[1]);
            days.add(new HourlySteps(date, hourValues(json), wake, bed));
        }
        return days;
    }

    /** The hour a time falls in, or the next when it's in the second half of the hour. */
    static int roundedHour(java.time.LocalTime time) {
        return time.getHour() + (time.getMinute() >= 30 ? 1 : 0);
    }

    /** A JSON array of 24 numbers, as {@code steps_by_hour} keeps it. */
    static List<Double> hourValues(String json) {
        String inner = json.strip();
        inner = inner.substring(1, inner.length() - 1);
        List<Double> values = new ArrayList<>();
        for (String part : inner.split(",")) {
            String value = part.strip();
            values.add(value.isEmpty() || value.equals("null") ? 0.0 : Double.parseDouble(value));
        }
        return values;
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
            openDecimals(userId, "measurement", row, 2, List.of("value_num", "value_num2"));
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
    public List<RecordedTotal> recordedTotals(UUID userId, LocalDate from, LocalDate to) {
        List<RecordedTotal> totals = new ArrayList<>();
        for (Object[] row : rows("""
                select t.occurred_on, st.key, t.name, t.value, t.provenance, t.updated_at
                from {h-schema}session_total t
                join {h-schema}session_type st on st.id = t.session_type_id
                where t.user_id = :user and t.occurred_on between :from and :to
                order by t.occurred_on, t.updated_at, t.id
                """, userId, from, to)) {
            totals.add(new RecordedTotal(
                    date(row[0]),
                    row[1].toString(),
                    sealed.text(userId, "session_total.name", row[2]),
                    sealed.decimal(userId, "session_total.value", row[3]).doubleValue(),
                    Provenance.valueOf(row[4].toString()),
                    instant(row[5])));
        }
        return totals;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<String> measurementUnit(UUID userId, String typeKey) {
        Query query = entityManager.createNativeQuery(
                "select unit from {h-schema}measurement_type where user_id = :user and key = :key");
        query.setParameter("user", userId);
        query.setParameter("key", typeKey);
        List<?> units = query.getResultList();
        return units.isEmpty()
                ? Optional.empty()
                : Optional.ofNullable(sealed.text(userId, "measurement_type.unit", units.getFirst()));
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
            openDecimals(userId, "food_entry", row, 3, ITEM_FOOD_VALUES);
            food.add(new DayItems.FoodItem(
                    sealed.text(userId, "food_entry.description", row[0]),
                    row[1].toString(),
                    instant(row[2]),
                    number(row[3]),
                    number(row[4]),
                    number(row[5]),
                    number(row[6]),
                    number(row[7])));
        }

        Set<UUID> excluded = overrides.excludedEntryIds(userId);
        SessionRegistry registry = registries.registry(userId);
        List<DayItems.ActivityItem> activities = new ArrayList<>();
        // A gym session's entry carries the larger of the devices' and the coach's figure; both are
        // on the session (FR-TRN-14). A device's own workout keeps its burn on its record.
        for (Object[] row : rows("""
                select e.id, e.description, e.source, e.type, e.occurred_at, e.active_kcal, e.steps,
                       e.duration_min, r.total_kcal, w.coach_kcal, w.kcal_source,
                       w.coach_total_kcal, e.session_type_id, w.watch_kcal, r.active_kcal
                from {h-schema}activity_entry e
                left join {h-schema}workout_session w on w.activity_entry_id = e.id and w.user_id = e.user_id
                left join {h-schema}external_ref r on r.entity_id = e.id and r.user_id = e.user_id
                     and r.link = 'own' and r.entity_type = 'activity_entry'
                     and e.source in ('HEALTH_CONNECT', 'APPLE_HEALTH')
                where e.user_id = :user and e.deleted_at is null and e.occurred_on between :from and :to
                order by e.occurred_at nulls last, e.created_at
                """, userId, date, date)) {
            if (excluded.contains(uuid(row[0]))) {
                continue;
            }
            String source = row[2].toString();
            String type = activityType(userId, row[3]);
            row[1] = sealed.text(userId, "activity_entry.description", row[1]);
            row[3] = type;
            openDecimals(userId, "activity_entry", row, 5, List.of("active_kcal", "steps", "duration_min"));
            row[8] = recordKcal(userId, row[8], row[14]);
            // A gym session's watch figure, else the device record's own.
            Integer watchKcal = sealed.integer(userId, "workout_session.watch_kcal", row[13]);
            if (watchKcal != null) {
                row[8] = watchKcal;
            }
            row[9] = sealed.integer(userId, "workout_session.coach_kcal", row[9]);
            row[11] = sealed.integer(userId, "workout_session.coach_total_kcal", row[11]);
            if (DEVICE_DAY.equals(type)) {
                // A device's day total has no record of its own burn (its record is the day).
                row[8] = null;
            }
            Optional<SessionRegistry.Type> session = DEVICE_DAY.equals(type)
                    ? Optional.empty()
                    : registry.resolve(uuidOrNull(row[12]), type, isDevice(source), WORKOUT.equals(source));
            if (session.isPresent() && !session.get().burns()) {
                // It added nothing to the day's burn, so it isn't one of the burn's items (FR-TRN-41).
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
                    row[10] == null ? null : row[10].toString(),
                    number(row[11]),
                    !isDevice(source)
                            && session.map(SessionRegistry.Type::countsAsExercise)
                                    .orElse(false)));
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

    /** Food values the day totals read, in the order the query selects them (from its second column). */
    private static final List<String> FOOD_VALUES =
            List.of("kcal", "protein_g", "carbs_g", "fat_g", "sugar_g", "fibre_g", "alcohol_std");

    /** Food values a day's items read, in the order the query selects them (from its fourth column). */
    private static final List<String> ITEM_FOOD_VALUES =
            List.of("kcal", "protein_g", "carbs_g", "fat_g", "alcohol_std");

    private String activityType(UUID userId, Object stored) {
        return sealed.text(userId, "activity_entry.type", stored);
    }

    /** Opens the encrypted values a native query returned, in place (FR-KEY-01). */
    private void openDecimals(UUID userId, String table, Object[] row, int first, List<String> columns) {
        for (int i = 0; i < columns.size(); i++) {
            row[first + i] = sealed.decimal(userId, table + "." + columns.get(i), row[first + i]);
        }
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

    private static boolean isDevice(String source) {
        return source != null && DEVICES.contains(source);
    }

    private static UUID uuidOrNull(Object value) {
        return value == null ? null : uuid(value);
    }

    private static int count(Object value) {
        return ((Number) value).intValue();
    }

    /**
     * A sum as SQL's {@code sum} gives it: exact (in decimal), and null when nothing was added, so a
     * day whose entries all lack a value has no figure rather than zero.
     */
    static final class Total {
        private BigDecimal sum;

        void add(Object value) {
            if (value == null) {
                return;
            }
            BigDecimal decimal = value instanceof BigDecimal d ? d : new BigDecimal(value.toString());
            sum = sum == null ? decimal : sum.add(decimal);
        }

        Double value() {
            return sum == null ? null : sum.doubleValue();
        }

        /** As {@code coalesce(sum(...), 0)}. */
        double orZero() {
            return sum == null ? 0 : sum.doubleValue();
        }
    }

    /** A day's food entries, added up: what {@code days} used to ask the database for. */
    private static final class FoodDay {
        private int count;
        private final Total kcal = new Total();
        private final Total protein = new Total();
        private final Total carbs = new Total();
        private final Total fat = new Total();
        private final Total sugar = new Total();
        private final Total fibre = new Total();
        private final Total alcohol = new Total();
        private final Total precise = new Total();
        private final Total estimated = new Total();
        private final Total reconstructed = new Total();
        private boolean breakfast;
        private boolean lunch;
        private boolean dinner;

        /** @param row occurred_on, kcal, protein, carbs, fat, sugar, fibre, alcohol, provenance, meal */
        void add(Object[] row) {
            count++;
            kcal.add(row[1]);
            protein.add(row[2]);
            carbs.add(row[3]);
            fat.add(row[4]);
            sugar.add(row[5]);
            fibre.add(row[6]);
            alcohol.add(row[7]);
            byProvenance(row[8], precise, estimated, reconstructed).add(row[1]);
            String meal = row[9] == null ? null : row[9].toString();
            breakfast |= "BREAKFAST".equals(meal);
            lunch |= "LUNCH".equals(meal);
            dinner |= "DINNER".equals(meal);
        }

        Food build() {
            return new Food(
                    count,
                    new NutritionTotals(
                            kcal.value(),
                            protein.value(),
                            carbs.value(),
                            fat.value(),
                            sugar.value(),
                            fibre.value(),
                            alcohol.value(),
                            new NutritionTotals.Meals(breakfast, lunch, dinner)),
                    new ProvenanceMix(precise.orZero(), estimated.orZero(), reconstructed.orZero()));
        }
    }

    /** A day's activity entries, added up, with the device's steps and kcal kept apart from the rest. */
    private static final class ActivityDay {
        private int count;
        private final Total deviceKcal = new Total();
        private final Total loggedKcal = new Total();
        private final Total deviceSteps = new Total();
        private final Total otherSteps = new Total();
        private final Total precise = new Total();
        private final Total estimated = new Total();
        private final Total reconstructed = new Total();

        /** @param row occurred_on, active_kcal, steps, source, provenance */
        void add(Object[] row) {
            count++;
            boolean device = isDevice(row[3] == null ? null : row[3].toString());
            (device ? deviceKcal : loggedKcal).add(row[1]);
            (device ? deviceSteps : otherSteps).add(row[2]);
            // A missing kcal counts as nothing, as coalesce(active_kcal, 0) did.
            byProvenance(row[4], precise, estimated, reconstructed).add(row[1] == null ? BigDecimal.ZERO : row[1]);
        }

        Activity build() {
            Double device = deviceSteps.value();
            return new Activity(
                    count,
                    deviceKcal.value(),
                    loggedKcal.value(),
                    device != null ? device : otherSteps.value(),
                    device,
                    new ProvenanceMix(precise.orZero(), estimated.orZero(), reconstructed.orZero()));
        }
    }

    /** The total a row's provenance adds to; any other provenance adds to none of them. */
    private static Total byProvenance(Object provenance, Total precise, Total estimated, Total reconstructed) {
        String name = provenance == null ? "" : provenance.toString();
        return switch (name) {
            case "PRECISE" -> precise;
            case "ESTIMATED" -> estimated;
            case "RECONSTRUCTED" -> reconstructed;
            default -> new Total();
        };
    }

    private record Food(int count, NutritionTotals totals, ProvenanceMix mix) {}

    private record Activity(
            int count, Double deviceKcal, Double loggedKcal, Double steps, Double deviceSteps, ProvenanceMix mix) {}
}
