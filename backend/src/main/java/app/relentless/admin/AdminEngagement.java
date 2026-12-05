package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminAiSummary;
import app.relentless.admin.AdminApi.AdminClientUse;
import app.relentless.admin.AdminApi.AdminDay;
import app.relentless.admin.AdminApi.AdminEngagementResponse;
import app.relentless.admin.AdminApi.AdminFunctionUse;
import app.relentless.admin.AdminApi.AdminOverviewResponse;
import app.relentless.admin.AdminApi.AdminPeopleResponse;
import app.relentless.admin.AdminApi.AdminPerson;
import app.relentless.admin.AdminApi.AdminRetentionResponse;
import app.relentless.admin.AdminApi.AdminRetentionRow;
import app.relentless.admin.AdminApi.AdminRetentionSummary;
import app.relentless.admin.AdminApi.AdminRetentionWeek;
import app.relentless.coach.usage.AiBudgetProperties;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.engagement.FunctionRegistry;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.settings.SettingsCatalog;
import app.relentless.user.ProfileService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who uses the app and how (FR-ADM-05 to FR-ADM-08), from {@code admin_people} and {@code
 * admin_usage_days}: labels, days and counts only.
 */
@Service
class AdminEngagement {

    /** The goals function: a day that used it while a goal was set is a goal check (FR-ADM-05). */
    static final String GOALS = "goals";

    /** The headline: goal checks on at least this many days in the fourth week (FR-ADM-18). */
    static final int HEADLINE_DAYS = 3;

    /** The most weeks the retention grid shows. */
    static final int MAX_WEEKS = 26;

    private static final BigDecimal DAYS_PER_MONTH = new BigDecimal("30.4375");
    private static final String BUDGET_SETTING = "ai.monthlyBudgetAud";

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final ProfileService profiles;
    private final AuditService audit;
    private final FunctionRegistry functions;
    private final AdminAiUsage ai;
    private final AiBudgetProperties budgets;
    private final SettingsCatalog settings;
    private final Clock clock;

    AdminEngagement(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            ProfileService profiles,
            AuditService audit,
            FunctionRegistry functions,
            AdminAiUsage ai,
            AiBudgetProperties budgets,
            SettingsCatalog settings,
            Clock clock) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.profiles = profiles;
        this.audit = audit;
        this.functions = functions;
        this.ai = ai;
        this.budgets = budgets;
        this.settings = settings;
        this.clock = clock;
    }

    /** One account from admin_people. */
    record Person(
            long memberNo,
            boolean isCaller,
            LocalDate joinedOn,
            @Nullable BigDecimal budgetSetting,
            BigDecimal aiMonthAud,
            @Nullable String ownAiProvider) {

        String key() {
            return isCaller ? "you" : "member-" + memberNo;
        }

        String label() {
            return isCaller ? "You" : "Member " + memberNo;
        }
    }

    /** One row from admin_usage_days. */
    record UseRow(
            String personKey,
            LocalDate day,
            @Nullable String function,
            String client,
            boolean active,
            long requests,
            boolean savedChanges,
            boolean hadGoal) {

        boolean goalCheck() {
            return active && hadGoal && GOALS.equals(function);
        }
    }

    /** Active days and goal checks per person. */
    private record Days(
            Map<String, Set<LocalDate>> active,
            Map<String, Set<LocalDate>> goalChecks,
            Map<String, Set<LocalDate>> saved) {

        static Days of(List<UseRow> rows) {
            Map<String, Set<LocalDate>> active = new HashMap<>();
            Map<String, Set<LocalDate>> checks = new HashMap<>();
            Map<String, Set<LocalDate>> saved = new HashMap<>();
            for (UseRow row : rows) {
                if (row.active()) {
                    active.computeIfAbsent(row.personKey(), k -> new TreeSet<>())
                            .add(row.day());
                }
                if (row.goalCheck()) {
                    checks.computeIfAbsent(row.personKey(), k -> new TreeSet<>())
                            .add(row.day());
                }
                if (row.savedChanges()) {
                    saved.computeIfAbsent(row.personKey(), k -> new TreeSet<>()).add(row.day());
                }
            }
            return new Days(active, checks, saved);
        }

        Set<LocalDate> activeOf(String person) {
            return active.getOrDefault(person, Set.of());
        }

        Set<LocalDate> checksOf(String person) {
            return goalChecks.getOrDefault(person, Set.of());
        }

        Set<LocalDate> savedOf(String person) {
            return saved.getOrDefault(person, Set.of());
        }

        long countIn(Set<LocalDate> days, LocalDate from, LocalDate to) {
            return days.stream()
                    .filter(d -> !d.isBefore(from) && !d.isAfter(to))
                    .count();
        }
    }

    @Transactional
    public AdminOverviewResponse overview(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to) {
        Period period = period(adminId, from, to);
        List<Person> people = people();
        LocalDate start = min(min(period.from(), period.today().minusDays(27)), earliest(people, period.from()));
        List<UseRow> rows = usage(start, max(period.to(), period.today()));
        Days days = Days.of(rows);
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "overview");

        int activeInPeriod = countActive(people, days, period.from(), period.to());
        int activeToday = countActive(people, days, period.today(), period.today());
        int active7 = countActive(people, days, period.today().minusDays(6), period.today());
        int active28 = countActive(people, days, period.today().minusDays(27), period.today());

        // Daily active people and AI cost across the period.
        Map<LocalDate, Set<String>> dailyActive = new TreeMap<>();
        for (UseRow row : rows) {
            if (row.active() && !row.day().isBefore(period.from()) && !row.day().isAfter(period.to())) {
                dailyActive.computeIfAbsent(row.day(), d -> new HashSet<>()).add(row.personKey());
            }
        }
        List<AdminAiUsage.Call> calls = ai.calls(
                period.from().atStartOfDay(period.zone()).toInstant(),
                period.to().plusDays(1).atStartOfDay(period.zone()).toInstant());
        Map<LocalDate, BigDecimal> dailyCost = new TreeMap<>();
        for (AdminAiUsage.Call call : calls) {
            dailyCost.merge(call.day(), call.costAud(), BigDecimal::add);
        }
        List<AdminDay> series = new ArrayList<>();
        long dailyActiveSum = 0;
        for (LocalDate d = period.from(); !d.isAfter(period.to()); d = d.plusDays(1)) {
            int active = dailyActive.getOrDefault(d, Set.of()).size();
            dailyActiveSum += active;
            series.add(new AdminDay(d, active, money(dailyCost.getOrDefault(d, BigDecimal.ZERO))));
        }
        int stickiness =
                activeInPeriod == 0 ? 0 : (int) Math.round(100.0 * dailyActiveSum / period.days() / activeInPeriod);

        // Retention at week 4: the fourth week since joining is days 21 to 27.
        int eligible = 0;
        int activeWeek4 = 0;
        int checkWeek4 = 0;
        int check3Week4 = 0;
        for (Person person : people) {
            if (period.today().isBefore(person.joinedOn().plusDays(28))) {
                continue;
            }
            eligible++;
            LocalDate weekStart = person.joinedOn().plusDays(21);
            LocalDate weekEnd = person.joinedOn().plusDays(27);
            if (days.countIn(days.activeOf(person.key()), weekStart, weekEnd) > 0) {
                activeWeek4++;
            }
            long checkDays = days.countIn(days.checksOf(person.key()), weekStart, weekEnd);
            if (checkDays > 0) {
                checkWeek4++;
            }
            if (checkDays >= HEADLINE_DAYS) {
                check3Week4++;
            }
        }

        BigDecimal periodCost = calls.stream().map(AdminAiUsage.Call::costAud).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal perActivePerson = activeInPeriod == 0
                ? BigDecimal.ZERO
                : periodCost
                        .multiply(DAYS_PER_MONTH)
                        .divide(BigDecimal.valueOf((long) activeInPeriod * period.days()), 2, RoundingMode.HALF_UP);
        BigDecimal monthToDate = people.stream().map(Person::aiMonthAud).reduce(BigDecimal.ZERO, BigDecimal::add);
        YearMonth month = YearMonth.from(period.today());
        BigDecimal projected = monthToDate
                .multiply(BigDecimal.valueOf(month.lengthOfMonth()))
                .divide(BigDecimal.valueOf(period.today().getDayOfMonth()), 2, RoundingMode.HALF_UP);
        BigDecimal highest = people.stream()
                .map(Person::aiMonthAud)
                .max(Comparator.naturalOrder())
                .orElse(BigDecimal.ZERO);

        return new AdminOverviewResponse(
                period.from(),
                period.to(),
                people.size(),
                activeInPeriod,
                activeToday,
                active7,
                active28,
                stickiness,
                new AdminRetentionSummary(eligible, activeWeek4, checkWeek4, check3Week4),
                new AdminAiSummary(
                        money(monthToDate), projected, perActivePerson, money(highest), budgets.ceilingAud()),
                series);
    }

    @Transactional
    public AdminPeopleResponse people(UUID adminId) {
        Period period = period(adminId, null, null);
        List<Person> people = people();
        LocalDate start = min(earliest(people, period.today()), period.today().minusDays(27));
        List<UseRow> rows = usage(start, period.today());
        Days days = Days.of(rows);
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "people");

        LocalDate from28 = period.today().minusDays(27);
        LocalDate from7 = period.today().minusDays(6);
        BigDecimal defaultBudget = settings.find(BUDGET_SETTING)
                .map(d -> d.defaultValue().decimalValue())
                .orElse(BigDecimal.ZERO);
        List<AdminPerson> out = new ArrayList<>();
        for (Person person : people) {
            Set<LocalDate> active = days.activeOf(person.key());
            LocalDate last = active.stream().max(Comparator.naturalOrder()).orElse(null);
            Set<Long> weeks = active.stream()
                    .filter(d -> !d.isBefore(person.joinedOn()))
                    .map(d -> ChronoUnit.DAYS.between(person.joinedOn(), d) / 7)
                    .collect(Collectors.toSet());
            Set<String> clients = new TreeSet<>();
            for (UseRow row : rows) {
                if (row.personKey().equals(person.key())
                        && !row.savedChanges()
                        && !row.day().isBefore(from28)) {
                    clients.add(row.client());
                }
            }
            BigDecimal own = person.budgetSetting();
            BigDecimal setting = own != null ? own : defaultBudget;
            BigDecimal ceiling = budgets.ceilingAud();
            BigDecimal budget = ceiling != null && setting.compareTo(ceiling) > 0 ? ceiling : setting;
            out.add(new AdminPerson(
                    person.key(),
                    person.label(),
                    person.joinedOn(),
                    last,
                    (int) days.countIn(active, from7, period.today()),
                    (int) days.countIn(active, from28, period.today()),
                    weeks.size(),
                    (int) days.countIn(days.checksOf(person.key()), from28, period.today()),
                    List.copyOf(clients),
                    money(person.aiMonthAud()),
                    money(budget),
                    person.aiMonthAud().compareTo(budget) >= 0,
                    person.ownAiProvider() == null ? null : ai.providerLabel(person.ownAiProvider())));
        }
        return new AdminPeopleResponse(out);
    }

    @Transactional
    public AdminEngagementResponse engagement(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to) {
        Period period = period(adminId, from, to);
        LocalDate previousFrom = period.from().minusDays(period.days());
        List<UseRow> rows = usage(previousFrom, period.to());
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "engagement");

        Set<String> activeDays = new HashSet<>();
        Map<String, Set<String>> people = new LinkedHashMap<>();
        Map<String, Long> requests = new HashMap<>();
        Map<String, Long> previous = new HashMap<>();
        Map<String, Set<String>> functionDays = new HashMap<>();
        Map<String, Set<String>> clientPeople = new TreeMap<>();
        Map<String, Long> clientRequests = new TreeMap<>();
        for (UseRow row : rows) {
            if (row.function() == null) {
                continue;
            }
            if (row.day().isBefore(period.from())) {
                previous.merge(row.function(), row.requests(), Long::sum);
                continue;
            }
            String personDay = row.personKey() + "|" + row.day();
            if (row.active()) {
                activeDays.add(personDay);
                functionDays
                        .computeIfAbsent(row.function(), f -> new HashSet<>())
                        .add(personDay);
            }
            people.computeIfAbsent(row.function(), f -> new HashSet<>()).add(row.personKey());
            requests.merge(row.function(), row.requests(), Long::sum);
            clientPeople.computeIfAbsent(row.client(), c -> new HashSet<>()).add(row.personKey());
            clientRequests.merge(row.client(), row.requests(), Long::sum);
        }
        List<AdminFunctionUse> uses = new ArrayList<>();
        for (FunctionRegistry.AppFunction function : functions.all()) {
            String id = function.id();
            int share = activeDays.isEmpty()
                    ? 0
                    : (int) Math.round(
                            100.0 * functionDays.getOrDefault(id, Set.of()).size() / activeDays.size());
            uses.add(new AdminFunctionUse(
                    id,
                    function.label(),
                    people.getOrDefault(id, Set.of()).size(),
                    requests.getOrDefault(id, 0L),
                    share,
                    previous.getOrDefault(id, 0L)));
        }
        uses.sort(Comparator.comparingLong(AdminFunctionUse::requests).reversed());
        List<AdminClientUse> clients = new ArrayList<>();
        clientPeople.forEach((client, who) ->
                clients.add(new AdminClientUse(client, who.size(), clientRequests.getOrDefault(client, 0L))));
        return new AdminEngagementResponse(period.from(), period.to(), uses, clients);
    }

    @Transactional
    public AdminRetentionResponse retention(UUID adminId) {
        Period period = period(adminId, null, null);
        List<Person> people = people();
        LocalDate start = max(earliest(people, period.today()), period.today().minusWeeks(MAX_WEEKS));
        Days days = Days.of(usage(start, period.today()));
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "retention");

        List<AdminRetentionRow> rows = new ArrayList<>();
        for (Person person : people) {
            long sinceJoining = ChronoUnit.DAYS.between(person.joinedOn(), period.today());
            int weeks = (int) Math.min(MAX_WEEKS, Math.max(0, sinceJoining / 7 + 1));
            List<AdminRetentionWeek> cells = new ArrayList<>();
            for (int w = 1; w <= weeks; w++) {
                LocalDate weekStart = person.joinedOn().plusDays(7L * (w - 1));
                LocalDate weekEnd = weekStart.plusDays(6);
                cells.add(new AdminRetentionWeek(
                        w,
                        (int) days.countIn(days.activeOf(person.key()), weekStart, weekEnd),
                        days.countIn(days.checksOf(person.key()), weekStart, weekEnd) > 0,
                        (int) days.countIn(days.checksOf(person.key()), weekStart, weekEnd),
                        days.countIn(days.savedOf(person.key()), weekStart, weekEnd) > 0));
            }
            rows.add(new AdminRetentionRow(person.key(), person.label(), person.joinedOn(), cells));
        }
        return new AdminRetentionResponse(rows);
    }

    private record Period(LocalDate from, LocalDate to, LocalDate today, ZoneId zone) {

        long days() {
            return ChronoUnit.DAYS.between(from, to) + 1;
        }
    }

    private Period period(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to) {
        rowLevelSecurity.bindUser(adminId);
        ZoneId zone = ZoneId.of(profiles.get(adminId).timezone());
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate last = to != null ? to : today;
        LocalDate first = from != null ? from : last.minusDays(AdminAiUsage.DEFAULT_DAYS - 1L);
        long days = ChronoUnit.DAYS.between(first, last) + 1;
        if (days < 1 || days > AdminAiUsage.MAX_DAYS) {
            throw Problems.badRequest("The period runs forwards and covers at most " + AdminAiUsage.MAX_DAYS + " days");
        }
        return new Period(first, last, today, zone);
    }

    /** Every account, in the order they joined. */
    private List<Person> people() {
        @SuppressWarnings("unchecked")
        List<Object[]> rows =
                entityManager.createNativeQuery("select * from admin_people()").getResultList();
        List<Person> people = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            people.add(new Person(
                    ((Number) r[0]).longValue(),
                    (Boolean) r[1],
                    toDate(r[2]),
                    (BigDecimal) r[3],
                    (BigDecimal) r[4],
                    (String) r[5]));
        }
        people.sort(Comparator.comparingLong(Person::memberNo));
        return people;
    }

    private List<UseRow> usage(LocalDate from, LocalDate to) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("select * from admin_usage_days(:from, :to)")
                .setParameter("from", Date.valueOf(from))
                .setParameter("to", Date.valueOf(to))
                .getResultList();
        List<UseRow> out = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            boolean caller = (Boolean) r[1];
            out.add(new UseRow(
                    caller ? "you" : "member-" + ((Number) r[0]).longValue(),
                    toDate(r[2]),
                    (String) r[3],
                    (String) r[4],
                    (Boolean) r[5],
                    ((Number) r[6]).longValue(),
                    "saved_changes".equals(r[7]),
                    (Boolean) r[8]));
        }
        return out;
    }

    private static int countActive(List<Person> people, Days days, LocalDate from, LocalDate to) {
        return (int) people.stream()
                .filter(p -> days.countIn(days.activeOf(p.key()), from, to) > 0)
                .count();
    }

    private static LocalDate earliest(List<Person> people, LocalDate otherwise) {
        return people.stream()
                .map(Person::joinedOn)
                .min(Comparator.naturalOrder())
                .orElse(otherwise);
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate toDate(Object value) {
        return value instanceof Date date ? date.toLocalDate() : (LocalDate) value;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
