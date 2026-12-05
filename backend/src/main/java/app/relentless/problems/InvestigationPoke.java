package app.relentless.problems;

import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Starts an investigation when something goes wrong (SPEC FR-ADM-19, D70): when a Something's off
 * note is sent or a new problem is recorded, pokes the owner's investigation task, a Claude
 * scheduled task with an API trigger, which then reads the reports through the investigator API.
 *
 * <p>The poke says only when the window starts and whether a note or a problem started it: never a
 * report's content, a person or anything about their health. A note pokes within {@link #noteGap},
 * a problem within {@link #problemGap}; what comes in between waits for the next poke, and a check
 * every minute sends one that's waiting. Off, and touching nothing, until both the task's address
 * and its token are set.
 */
@Service
public class InvestigationPoke {

    private static final Logger log = LoggerFactory.getLogger(InvestigationPoke.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final EntityManager entityManager;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final String fireUrl;
    private final String fireToken;
    private final String betaHeader;
    private final Duration noteGap;
    private final Duration problemGap;
    private final @Nullable HttpClient http;
    private final @Nullable ScheduledExecutorService executor;

    InvestigationPoke(
            EntityManager entityManager,
            PlatformTransactionManager transactionManager,
            JsonMapper json,
            @Value("${relentless.investigation.fire-url:}") String fireUrl,
            @Value("${relentless.investigation.fire-token:}") String fireToken,
            @Value("${relentless.investigation.beta-header:experimental-cc-routine-2026-04-01}") String betaHeader,
            @Value("${relentless.investigation.note-gap:2m}") Duration noteGap,
            @Value("${relentless.investigation.problem-gap:15m}") Duration problemGap) {
        this.entityManager = entityManager;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        this.json = json;
        this.fireUrl = fireUrl.strip();
        this.fireToken = fireToken.strip();
        this.betaHeader = betaHeader;
        this.noteGap = noteGap;
        this.problemGap = problemGap;
        if (enabled()) {
            this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
            ScheduledExecutorService pokes = Executors.newSingleThreadScheduledExecutor(
                    Thread.ofVirtual().name("investigation-poke").factory());
            this.executor = pokes;
            // A poke that had to wait goes once its gap is up, while this instance runs.
            pokes.scheduleWithFixedDelay(() -> poke(false, false), 1, 1, TimeUnit.MINUTES);
            log.info("Investigations start themselves: on");
        } else {
            this.http = null;
            this.executor = null;
        }
    }

    /** Whether the task's address and token are both set. */
    public boolean enabled() {
        return !fireUrl.isEmpty() && !fireToken.isEmpty();
    }

    /** A Something's off note was saved: poke once the caller's transaction commits. */
    void noteSent() {
        afterCommit(true, false);
    }

    /** A problem was recorded for the first time today for this person: poke once it commits. */
    void problemSeen(String kind) {
        // A log that went through when tried again needs no investigation of its own.
        if (!"log_retry".equals(kind)) {
            afterCommit(false, true);
        }
    }

    private void afterCommit(boolean note, boolean problem) {
        if (!enabled()) {
            return;
        }
        ScheduledExecutorService pokes = Objects.requireNonNull(executor);
        Runnable poke = () -> pokes.execute(() -> poke(note, problem));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    poke.run();
                }
            });
        } else {
            poke.run();
        }
    }

    /** Claims a poke if one is due, and sends it. Never throws: it runs on its own thread. */
    void poke(boolean note, boolean problem) {
        try {
            Optional<Claim> claim = claim(note, problem);
            if (claim.isEmpty()) {
                return;
            }
            Claim c = claim.get();
            int status = send(c);
            if (status / 100 == 2) {
                log.info("Investigation poked ({})", c.reason());
            } else {
                log.warn("Investigation poke refused: HTTP {}", status);
                failed(c);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | java.io.IOException e) {
            log.warn("Investigation poke failed: {}", e.getClass().getSimpleName());
        }
    }

    record Claim(Instant since, String reason) {}

    private Optional<Claim> claim(boolean note, boolean problem) {
        return transactions.execute(status -> {
            @SuppressWarnings("unchecked")
            List<Object[]> rows = entityManager
                    .createNativeQuery("""
                            select * from investigation_poke_claim(:note, :problem,
                                make_interval(secs => :noteGap), make_interval(secs => :problemGap))
                            """)
                    .setParameter("note", note)
                    .setParameter("problem", problem)
                    .setParameter("noteGap", (double) noteGap.toSeconds())
                    .setParameter("problemGap", (double) problemGap.toSeconds())
                    .getResultList();
            return rows.stream().findFirst().map(r -> new Claim(toInstant(r[0]), (String) r[1]));
        });
    }

    private void failed(Claim claim) {
        try {
            transactions.executeWithoutResult(status -> entityManager
                    .createNativeQuery("select investigation_poke_failed(:since, :reason)")
                    .setParameter("since", Timestamp.from(claim.since()))
                    .setParameter("reason", claim.reason())
                    .getSingleResult());
        } catch (RuntimeException e) {
            log.warn("Couldn't keep a failed poke for later: {}", e.getClass().getSimpleName());
        }
    }

    private int send(Claim claim) throws java.io.IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(fireUrl))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + fireToken)
                .header("anthropic-beta", betaHeader)
                .header("anthropic-version", "2023-06-01")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("text", text(claim)))))
                .build();
        return Objects.requireNonNull(http)
                .send(request, HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }

    /** What the task is told: the window and what started it, and nothing from any report. */
    static String text(Claim claim) {
        String what = "note".equals(claim.reason()) ? "a Something's off note" : "a new problem";
        return "New reports in Relentless since " + claim.since().truncatedTo(ChronoUnit.SECONDS)
                + " (UTC), starting with " + what + ".";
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

    @PreDestroy
    void stop() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
