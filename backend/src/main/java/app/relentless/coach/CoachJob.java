package app.relentless.coach;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * One thing for the coach to write.
 *
 * @param periodStart first day it covers, in the user's timezone
 * @param subjectId what it's about, such as the gym session for a session review; null if nothing
 * @param userText what the user wrote (a question, a log), stored with the output and checked for
 *     warning signs; null if nothing
 * @param userMessage the message the run starts with
 * @param followUpOf an earlier output whose conversation this continues, or null
 */
public record CoachJob(
        CoachTask task,
        LocalDate periodStart,
        LocalDate periodEnd,
        UUID subjectId,
        String userText,
        String userMessage,
        UUID followUpOf) {

    public CoachJob {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(periodStart, "periodStart");
        Objects.requireNonNull(periodEnd, "periodEnd");
        Objects.requireNonNull(userMessage, "userMessage");
    }

    /** The weekly review of the week from {@code weekStart} (FR-COACH-04). */
    public static CoachJob weeklyReview(LocalDate weekStart) {
        return new CoachJob(
                CoachTask.WEEKLY_REVIEW,
                weekStart,
                weekStart.plusDays(6),
                null,
                null,
                "Write my weekly review for the week in the system message.",
                null);
    }

    /** The review of a gym session just finished (FR-COACH-03). */
    public static CoachJob sessionReview(UUID sessionId, LocalDate today) {
        return new CoachJob(
                CoachTask.SESSION_REVIEW,
                today,
                today,
                sessionId,
                null,
                "I've just finished a gym session. Review it. Its id is " + sessionId + ".",
                null);
    }

    /**
     * A question (FR-COACH-05), on its own or following up an earlier answer.
     *
     * @param thread the first answer of the conversation, or null for a new one
     * @param followUpOf the answer being followed up, or null
     */
    public static CoachJob question(String question, LocalDate today, UUID thread, UUID followUpOf) {
        return new CoachJob(CoachTask.ASK, today, today, thread, question, question, followUpOf);
    }

    /** A short reaction to something just logged (FR-COACH-02). */
    public static CoachJob postLogFeedback(String logged, LocalDate day) {
        return new CoachJob(
                CoachTask.POST_LOG_FEEDBACK, day, day, null, logged, "I've just logged this:\n" + logged, null);
    }

    /** Today's daily briefing (FR-COACH-01). */
    public static CoachJob briefing(LocalDate today) {
        return new CoachJob(CoachTask.BRIEFING, today, today, null, null, "Write my daily briefing for today.", null);
    }
}
