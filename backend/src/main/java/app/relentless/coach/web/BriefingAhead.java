package app.relentless.coach.web;

import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStatus;
import app.relentless.coach.output.CoachOutputStore;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Writes today's briefing before anyone asks for it (FR-COACH-01), for an account whose first look
 * at Coach shouldn't wait on the AI, such as a demo just opened (FR-ACC-12). The app finds it being
 * written or ready, as it would after writing it on another device.
 */
@Component
public class BriefingAhead implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(BriefingAhead.class);

    private final CoachService coach;
    private final CoachOutputStore store;
    private final CoachStreams streams;
    private final ExecutorService checks = Executors.newVirtualThreadPerTaskExecutor();

    BriefingAhead(CoachService coach, CoachOutputStore store, CoachStreams streams) {
        this.coach = coach;
        this.store = store;
        this.streams = streams;
    }

    /**
     * Starts today's briefing in the background, unless there is one already (being written or
     * ready) or the coach may not write one now: no consent to AI processing, or no budget left.
     * Returns at once, and may be called once a transaction has committed: its work runs on its
     * own thread, in transactions of its own.
     */
    public void write(UUID userId) {
        checks.execute(() -> start(userId));
    }

    private void start(UUID userId) {
        try {
            LocalDate today = coach.today(userId);
            Optional<CoachApi.CoachOutput> newest = store.latest(userId, CoachTask.BRIEFING, today);
            if (newest.isPresent() && newest.get().status() != CoachOutputStatus.FAILED) {
                return;
            }
            CoachJob job = CoachJob.briefing(today);
            // Throws when it may not run now, or someone started it a moment ago: the app shows why.
            UUID outputId = coach.start(userId, job);
            streams.runUnwatched(userId, outputId, job);
        } catch (RuntimeException e) {
            log.debug("Not writing a briefing ahead: {}", e.getClass().getSimpleName());
        }
    }

    @Override
    public void destroy() {
        checks.shutdown();
    }
}
