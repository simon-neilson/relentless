package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminFirstRunResponse;
import app.relentless.admin.AdminApi.AdminFirstRunRow;
import app.relentless.admin.AdminApi.AdminFirstRunStep;
import app.relentless.admin.AdminApi.AdminNote;
import app.relentless.admin.AdminApi.AdminProblem;
import app.relentless.admin.AdminApi.AdminProblemsResponse;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.problems.ProblemReports;
import app.relentless.user.ProfileService;
import jakarta.persistence.EntityManager;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Where the app goes wrong for people (SPEC FR-ADM-15 to FR-ADM-17): problems, Something's off
 * notes and the first-run funnel, from the {@code admin_problems}, {@code admin_notes} and {@code
 * admin_first_run} database functions.
 */
@Service
class AdminProblems {

    private static final Logger log = LoggerFactory.getLogger(AdminProblems.class);

    /** A note comes with the problems its sender met this long before it (FR-ADM-16). */
    static final Duration NOTE_LOOK_BACK = Duration.ofMinutes(10);

    /** The first-run view's default period: people who joined in the last 90 days. */
    static final int FIRST_RUN_DEFAULT_DAYS = 90;

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final ProfileService profiles;
    private final AuditService audit;
    private final ProblemReports reports;
    private final Clock clock;

    AdminProblems(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            ProfileService profiles,
            AuditService audit,
            ProblemReports reports,
            Clock clock) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.profiles = profiles;
        this.audit = audit;
        this.reports = reports;
        this.clock = clock;
    }

    private record Period(LocalDate from, LocalDate to, Instant start, Instant end) {}

    /** A problem with whose it was, for matching to notes. */
    private record Seen(String key, AdminProblem problem) {}

    @Transactional
    public AdminProblemsResponse problems(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to) {
        return problems(adminId, from, to, "problems");
    }

    /**
     * As {@link #problems(UUID, LocalDate, LocalDate)}, audited as {@code view}: the investigator's
     * reads are told apart from the owner's own (FR-ADM-19).
     */
    @Transactional
    AdminProblemsResponse problems(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to, String view) {
        Period period = period(adminId, from, to, AdminAiUsage.DEFAULT_DAYS);
        entityManager.createNativeQuery("select admin_purge_problems()").getSingleResult();
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", view);

        List<Seen> seen = new ArrayList<>();
        for (Object[] r :
                rows("select * from admin_problems(:from, :to)", period.start().minus(NOTE_LOOK_BACK), period.end())) {
            String key = key((Boolean) r[1], (Boolean) r[2], ((Number) r[0]).longValue());
            seen.add(new Seen(
                    key,
                    new AdminProblem(
                            key,
                            label(key),
                            toDate(r[3]),
                            (String) r[4],
                            (String) r[5],
                            (String) r[6],
                            (String) r[7],
                            (String) r[8],
                            (String) r[9],
                            ((Number) r[10]).intValue(),
                            toInstant(r[11]),
                            toInstant(r[12]),
                            (Boolean) r[13])));
        }

        List<AdminNote> notes = new ArrayList<>();
        for (Object[] r : rows("select * from admin_notes(:from, :to)", period.start(), period.end())) {
            UUID owner = (UUID) r[0];
            String key = key((Boolean) r[2], (Boolean) r[3], ((Number) r[1]).longValue());
            Instant at = toInstant(r[4]);
            List<AdminProblem> before = seen.stream()
                    .filter(s -> s.key().equals(key))
                    .map(Seen::problem)
                    .filter(p -> !p.lastAt().isAfter(at.plusSeconds(60))
                            && !p.lastAt().isBefore(at.minus(NOTE_LOOK_BACK)))
                    .toList();
            notes.add(new AdminNote(
                    key,
                    label(key),
                    at,
                    (String) r[5],
                    (String) r[6],
                    (String) r[7],
                    words(owner, (byte[]) r[8]),
                    before,
                    (String) r[9],
                    (Boolean) r[10]));
        }

        List<AdminProblem> problems = seen.stream()
                .map(Seen::problem)
                .filter(p -> !p.lastAt().isBefore(period.start()))
                .toList();
        return new AdminProblemsResponse(period.from(), period.to(), notes, problems);
    }

    /**
     * A note's screenshot, as a JPEG, while it's kept (FR-ADM-16). Each look is audited.
     *
     * @return empty when there's none by that ref, or it's been erased
     */
    @Transactional
    public Optional<byte[]> screenshot(UUID adminId, String ref) {
        return screenshot(adminId, ref, "problems-screenshot");
    }

    /** As {@link #screenshot(UUID, String)}, audited as {@code view} (FR-ADM-19). */
    @Transactional
    Optional<byte[]> screenshot(UUID adminId, String ref, String view) {
        rowLevelSecurity.bindUser(adminId);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("select * from admin_note_screenshot(:ref)")
                .setParameter("ref", ref)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] row = rows.getFirst();
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", view);
        try {
            return Optional.of(reports.openScreenshot((UUID) row[0], (byte[]) row[1]));
        } catch (RuntimeException e) {
            log.warn("Couldn't open a note's screenshot: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Transactional
    public AdminFirstRunResponse firstRun(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to) {
        Period period = period(adminId, from, to, FIRST_RUN_DEFAULT_DAYS);
        audit.record(adminId, AuditActor.ADMIN, AuditAction.ADMIN_VIEWED, "admin_view", "first-run");

        List<AdminFirstRunRow> rows = new ArrayList<>();
        for (Object[] r : rows("select * from admin_first_run()", null, null)) {
            LocalDate joined = toDate(r[2]);
            if (joined.isBefore(period.from()) || joined.isAfter(period.to())) {
                continue;
            }
            String key = key((Boolean) r[1], false, ((Number) r[0]).longValue());
            rows.add(new AdminFirstRunRow(
                    key,
                    label(key),
                    joined,
                    (Boolean) r[3],
                    minutes(r[4]),
                    minutes(r[5]),
                    minutes(r[6]),
                    minutes(r[7]),
                    minutes(r[8]),
                    r[9] == null ? null : ((Number) r[9]).intValue()));
        }
        rows.sort(Comparator.comparing(AdminFirstRunRow::joinedOn).reversed());

        List<AdminFirstRunStep> steps = List.of(
                step("consent", "Agreed to the terms", rows, false, AdminFirstRunRow::consentMinutes),
                step("device", "Connected a device", rows, true, AdminFirstRunRow::deviceMinutes),
                step("goal_set", "Set a goal", rows, false, AdminFirstRunRow::goalSetMinutes),
                step("goal_seen", "Saw a goal's progress", rows, true, AdminFirstRunRow::goalSeenMinutes),
                step("logged", "Logged something", rows, false, AdminFirstRunRow::loggedMinutes),
                step(
                        "returned",
                        "Came back another day",
                        rows,
                        false,
                        row -> row.returnedDays() == null ? null : row.returnedDays() * 24L * 60L));
        return new AdminFirstRunResponse(period.from(), period.to(), rows.size(), steps, rows);
    }

    private static AdminFirstRunStep step(
            String key,
            String label,
            List<AdminFirstRunRow> rows,
            boolean recordedOnly,
            Function<AdminFirstRunRow, @Nullable Long> minutes) {
        List<AdminFirstRunRow> counted =
                rows.stream().filter(r -> !recordedOnly || !r.beforeRecording()).toList();
        List<Long> done = counted.stream()
                .map(minutes)
                .filter(Objects::nonNull)
                .map(m -> Math.max(0L, m))
                .sorted()
                .toList();
        Long median = done.isEmpty() ? null : done.get((done.size() - 1) / 2);
        return new AdminFirstRunStep(key, label, done.size(), counted.size(), median);
    }

    private String words(UUID owner, byte @Nullable [] sealed) {
        if (sealed == null) {
            return "";
        }
        try {
            return reports.openWords(owner, sealed);
        } catch (RuntimeException e) {
            log.warn("Couldn't open a note's words: {}", e.getClass().getSimpleName());
            return "(couldn't be opened)";
        }
    }

    private List<Object[]> rows(String sql, @Nullable Instant from, @Nullable Instant to) {
        var query = entityManager.createNativeQuery(sql);
        if (from != null && to != null) {
            query.setParameter("from", Timestamp.from(from)).setParameter("to", Timestamp.from(to));
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows;
    }

    private Period period(UUID adminId, @Nullable LocalDate from, @Nullable LocalDate to, int defaultDays) {
        rowLevelSecurity.bindUser(adminId);
        ZoneId zone = ZoneId.of(profiles.get(adminId).timezone());
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate last = to != null ? to : today;
        LocalDate first = from != null ? from : last.minusDays(defaultDays - 1L);
        long days = ChronoUnit.DAYS.between(first, last) + 1;
        if (days < 1 || days > AdminAiUsage.MAX_DAYS) {
            throw Problems.badRequest("The period runs forwards and covers at most " + AdminAiUsage.MAX_DAYS + " days");
        }
        return new Period(
                first,
                last,
                first.atStartOfDay(zone).toInstant(),
                last.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private static String key(boolean caller, boolean demo, long memberNo) {
        if (demo) {
            return "demo";
        }
        return caller ? "you" : "member-" + memberNo;
    }

    private static String label(String key) {
        return switch (key) {
            case "you" -> "You";
            case "demo" -> "Demo";
            default -> "Member " + key.substring("member-".length());
        };
    }

    private static @Nullable Long minutes(@Nullable Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static LocalDate toDate(Object value) {
        return value instanceof Date date ? date.toLocalDate() : (LocalDate) value;
    }

    private static Instant toInstant(Object value) {
        return switch (value) {
            case Instant instant -> instant;
            case OffsetDateTime odt -> odt.toInstant();
            case Timestamp ts -> ts.toInstant();
            default ->
                throw new IllegalStateException(
                        "Not a time: " + value.getClass().getSimpleName());
        };
    }
}
