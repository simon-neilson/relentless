package app.relentless.problems;

import app.relentless.common.crypto.ServerSealer;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.problems.ProblemsApi.ProblemReportItem;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records problems and Something's off notes (SPEC FR-ADM-15, FR-ADM-16, D64). The same problem
 * from the same person on the same day is one row with a count; nothing here holds health data.
 */
@Service
public class ProblemReports {

    /** Where a note's words are sealed, which binds them to the column (ServerSealer). */
    static final String NOTE_PURPOSE = "feedback_note.words";

    /** Where a note's screenshot is sealed (ServerSealer). */
    static final String SCREENSHOT_PURPOSE = "feedback_note.screenshot";

    /**
     * How long a screenshot is kept (FR-ADM-16, §9.5). The nightly sweep erases it after this
     * ({@code db/retention/070_feedback_note_screenshot.sql}), and the console stops showing it.
     */
    public static final Duration SCREENSHOT_KEPT = Duration.ofDays(30);

    /** Most times one report may count, so a runaway loop can't swamp a row. */
    static final int MAX_COUNT = 1000;

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final ServerSealer sealer;
    private final InvestigationPoke investigation;
    private final SecureRandom random = new SecureRandom();

    ProblemReports(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            ServerSealer sealer,
            InvestigationPoke investigation) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.sealer = sealer;
        this.investigation = investigation;
    }

    /** A batch from an app. {@code client} is the request's client: android, ios, web or other. */
    @Transactional
    public void record(UUID userId, String client, @Nullable String build, List<ProblemReportItem> items) {
        rowLevelSecurity.bindUser(userId);
        String cleanBuild = ProblemText.build(build);
        for (ProblemReportItem item : items) {
            String screen = ProblemText.route(item.screen());
            String detail = detail(item);
            String stack = ProblemText.stack(item.stack());
            Integer sent = item.count();
            int count = sent == null ? 1 : Math.clamp(sent, 1, MAX_COUNT);
            upsert(userId, item.kind(), client, cleanBuild, screen, detail, stack, count);
        }
    }

    /**
     * A request the server failed for a signed-in person, counted against its function. Called for
     * every 5xx answer, so it never throws.
     */
    @Transactional
    public void recordServer(UUID userId, String function, String method, @Nullable String route, int status) {
        rowLevelSecurity.bindUser(userId);
        String detail = ProblemText.method(method) + " " + ProblemText.route(route) + " · " + status;
        upsert(userId, "server", "server", "", ProblemText.route(function), detail, "", 1);
    }

    /**
     * A coach or log turn that ended with no reply because its AI call failed, counted against
     * the task. {@code cause} is the kind of failure and the API's error type, never request or
     * answer text. Called from the turn, so it never throws.
     */
    @Transactional
    public void recordTurnFailure(UUID userId, String task, String cause) {
        rowLevelSecurity.bindUser(userId);
        String detail = "AI turn failed · " + ProblemText.detail(cause);
        upsert(userId, "server", "server", "", ProblemText.route("ai/" + task), detail, "", 1);
    }

    /**
     * A Something's off note. Words are optional; empty words are kept as none. A screenshot, when
     * the person kept it, is cleaned, sealed with the server's key and kept 30 days.
     */
    @Transactional
    public void note(
            UUID userId,
            String client,
            @Nullable String build,
            @Nullable String screen,
            @Nullable String words,
            byte @Nullable [] screenshot) {
        byte[] picture = screenshot == null ? null : Screenshots.clean(screenshot);
        rowLevelSecurity.bindUser(userId);
        String text = words == null ? "" : words.strip();
        entityManager
                .createNativeQuery("""
                        insert into feedback_note (user_id, client, build, screen, words, screenshot, screenshot_ref)
                        values (:userId, :client, :build, :screen, :words, :screenshot, :ref)
                        """)
                .setParameter("userId", userId)
                .setParameter("client", client)
                .setParameter("build", ProblemText.build(build))
                .setParameter("screen", ProblemText.route(screen))
                .setParameter("words", text.isEmpty() ? null : sealer.seal(userId, NOTE_PURPOSE, text))
                .setParameter(
                        "screenshot", picture == null ? null : sealer.sealBytes(userId, SCREENSHOT_PURPOSE, picture))
                .setParameter("ref", picture == null ? null : ref())
                .executeUpdate();
        investigation.noteSent();
    }

    /** Opens a note's screenshot for the admin console or the person's own export: a JPEG. */
    public byte[] openScreenshot(UUID userId, byte[] sealed) {
        return sealer.openBytes(userId, SCREENSHOT_PURPOSE, sealed);
    }

    /**
     * What the console asks for a screenshot by: random, and not the note's id or anything else
     * that could be matched to a person.
     */
    private String ref() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Opens a note's words for the admin console or the person's own export. */
    public String openWords(UUID userId, byte[] sealed) {
        return sealer.open(userId, NOTE_PURPOSE, sealed);
    }

    private void upsert(
            UUID userId,
            String kind,
            String client,
            String build,
            String screen,
            String detail,
            String stack,
            int count) {
        Object inserted = entityManager
                .createNativeQuery("""
                        with saved as (
                        insert into problem_report
                            (user_id, day, fingerprint, kind, client, build, screen, detail, stack, count)
                        values (:userId,
                                (now() at time zone (select u.timezone from app_user u where u.id = :userId))::date,
                                :fingerprint, :kind, :client, :build, :screen, :detail, :stack, :count)
                        on conflict (user_id, day, fingerprint) do update
                        set count = least(problem_report.count + excluded.count, 1000000),
                            last_at = now(),
                            build = excluded.build,
                            stack = excluded.stack
                        returning (xmax = 0) as inserted)
                        select inserted from saved
                        """)
                .setParameter("userId", userId)
                .setParameter("fingerprint", fingerprint(kind, client, screen, detail, stack))
                .setParameter("kind", kind)
                .setParameter("client", client)
                .setParameter("build", build)
                .setParameter("screen", screen)
                .setParameter("detail", detail)
                .setParameter("stack", stack)
                .setParameter("count", count)
                .getSingleResult();
        // The first time today this person met this problem: an investigation may want it (FR-ADM-19).
        if (Boolean.TRUE.equals(inserted)) {
            investigation.problemSeen(kind);
        }
    }

    /** A failed request's method, route and status, then the error's message. */
    static String detail(ProblemReportItem item) {
        StringBuilder out = new StringBuilder();
        String method = ProblemText.method(item.method());
        String route = ProblemText.route(item.route());
        if (!method.isEmpty() || !route.isEmpty()) {
            out.append((method + " " + route).strip());
        }
        if (item.status() != null) {
            out.append(out.isEmpty() ? "" : " · ").append(item.status());
        }
        String message = ProblemText.detail(item.message());
        if (!message.isEmpty()) {
            out.append(out.isEmpty() ? "" : " · ").append(message);
        }
        return cut(out.toString());
    }

    /** The same kind, client, screen, detail and top code location is the same problem. */
    static String fingerprint(String kind, String client, String screen, String detail, String stack) {
        String top = stack.lines().filter(l -> !l.isBlank()).findFirst().orElse("");
        String key = String.join("\u0000", kind, client, screen, detail, top);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always there", e);
        }
    }

    private static String cut(String text) {
        return text.length() <= ProblemText.DETAIL_MAX ? text : text.substring(0, ProblemText.DETAIL_MAX);
    }
}
