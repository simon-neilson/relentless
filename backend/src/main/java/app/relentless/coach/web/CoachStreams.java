package app.relentless.coach.web;

import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.agent.AgentListener;
import app.relentless.coach.agent.CoachAiException;
import app.relentless.coach.output.CoachApi;
import app.relentless.common.crypto.KeyUnlock;
import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Streams a coaching run to the app over Server-Sent Events (SPEC §6.6, NFR-UX-02).
 *
 * <p>Events, each with a JSON body:
 *
 * <ul>
 *   <li>{@code phase} {@code {"phase": "THINKING" | "CHECKING_DATA" | "REVISING"}}: what the coach
 *       is doing.
 *   <li>{@code text} {@code {"delta": "..."}}: more of the answer.
 *   <li>{@code reset} {@code {}}: drop the text so far; it was a step on the way.
 *   <li>{@code done}: the finished {@code CoachOutput}. The stream then ends.
 *   <li>{@code error} {@code {"code": "...", "message": "..."}}: it couldn't finish. The stream ends.
 * </ul>
 *
 * <p>Consent, the budget and a run already in progress are checked before the stream opens, so
 * those come back as ordinary problem responses (403, 429, 409).
 */
@Component
public class CoachStreams implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(CoachStreams.class);
    private static final Duration STREAM_GRACE = Duration.ofSeconds(30);

    private final CoachService coach;
    private final app.relentless.coach.CoachTasks tasks;
    private final ExecutorService runs = Executors.newVirtualThreadPerTaskExecutor();

    CoachStreams(CoachService coach, app.relentless.coach.CoachTasks tasks) {
        this.coach = coach;
        this.tasks = tasks;
    }

    /** Starts the job and streams it. */
    public SseEmitter stream(UUID userId, CoachJob job) {
        UUID outputId = coach.start(userId, job);
        SseEmitter emitter = new SseEmitter(
                tasks.get(job.task()).timeout().plus(STREAM_GRACE).toMillis());
        runs.execute(KeyUnlock.carry(() -> run(userId, outputId, job, emitter)));
        return emitter;
    }

    /**
     * Writes an output {@link CoachService#start} recorded, in the background with no one watching.
     * It's stored as any other, for the app to find.
     */
    void runUnwatched(UUID userId, UUID outputId, CoachJob job) {
        runs.execute(KeyUnlock.carry(() -> {
            try {
                coach.run(userId, outputId, job, AgentListener.NONE);
            } catch (CoachAiException e) {
                log.info(
                        "Coach run for {} written ahead didn't finish: {}",
                        job.task().key(),
                        e.failure());
            } catch (RuntimeException e) {
                log.error("Coach run for {} written ahead failed", job.task().key(), e);
            }
        }));
    }

    /** Streams an output that's already written: just its {@code done} event. */
    public SseEmitter finished(CoachApi.CoachOutput output) {
        SseEmitter emitter = new SseEmitter(STREAM_GRACE.toMillis());
        send(emitter, "done", output);
        emitter.complete();
        return emitter;
    }

    private void run(UUID userId, UUID outputId, CoachJob job, SseEmitter emitter) {
        Listener listener = new Listener(emitter);
        try {
            CoachApi.CoachOutput output = coach.run(userId, outputId, job, listener);
            send(emitter, "done", output);
            emitter.complete();
        } catch (CoachAiException e) {
            String words = e.forPerson() != null ? e.forPerson() : message(e.failure());
            send(emitter, "error", Map.of("code", e.failure().name(), "message", words));
            emitter.complete();
        } catch (RuntimeException e) {
            log.error("Coach run for {} failed", job.task().key(), e);
            send(emitter, "error", Map.of("code", "FAILED", "message", "Something went wrong. Try again."));
            emitter.complete();
        }
    }

    static String message(CoachAiException.Failure failure) {
        return switch (failure) {
            case REFUSED -> "The coach couldn't write this one. Try asking another way.";
            case TIMEOUT -> "The coach took too long. Try again.";
            case TRUNCATED, TOO_MANY_STEPS -> "The coach couldn't finish this one. Try again.";
            case UNAVAILABLE -> "The coach can't be reached right now. Try again soon.";
        };
    }

    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // The app went away. The run carries on and its output is stored, ready for next time.
        }
    }

    private record Listener(SseEmitter emitter) implements AgentListener {
        @Override
        public void onPhase(Phase phase) {
            send(emitter, "phase", Map.of("phase", phase.name().toUpperCase(Locale.ROOT)));
        }

        @Override
        public void onText(String delta) {
            send(emitter, "text", Map.of("delta", delta));
        }

        @Override
        public void onReset() {
            send(emitter, "reset", Map.of());
        }
    }

    @Override
    public void destroy() {
        runs.shutdown();
    }
}
