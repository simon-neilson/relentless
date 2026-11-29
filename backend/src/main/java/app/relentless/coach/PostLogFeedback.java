package app.relentless.coach;

import app.relentless.coach.agent.AgentListener;
import app.relentless.coach.agent.CoachAiException;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.coach.usage.BudgetService;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * A short reaction from the coach after a log (FR-COACH-02). Its length and tone come from the
 * user's context, and the {@code feedback.postLog} setting turns it off.
 *
 * <p>For logging (M4) to call after each save. It never gets in the way of the log: when it's off,
 * paused, already running or fails, there's simply no reaction.
 */
@Service
public class PostLogFeedback {

    private static final Logger log = LoggerFactory.getLogger(PostLogFeedback.class);

    private final CoachService coach;
    private final CoachGuard guard;

    PostLogFeedback(CoachService coach, CoachGuard guard) {
        this.coach = coach;
        this.guard = guard;
    }

    /**
     * Writes the reaction, waiting for it.
     *
     * @param logged what was logged, in plain words
     * @param day the day it was logged for, or null for today
     * @return the reaction, or empty if the user has turned reactions off or there's none to give
     */
    public Optional<CoachApi.CoachOutput> react(UUID userId, String logged, LocalDate day) {
        if (!guard.postLogFeedbackOn(userId) || !guard.aiAllowed(userId)) {
            return Optional.empty();
        }
        CoachJob job = CoachJob.postLogFeedback(logged, day == null ? coach.today(userId) : day);
        UUID outputId;
        try {
            outputId = coach.start(userId, job);
        } catch (BudgetService.BudgetPausedException | CoachOutputStore.AlreadyGeneratingException e) {
            return Optional.empty();
        }
        try {
            return Optional.of(coach.run(userId, outputId, job, AgentListener.NONE));
        } catch (CoachAiException e) {
            log.info("No post-log reaction: {}", e.failure());
            return Optional.empty();
        }
    }
}
