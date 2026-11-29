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

    /** Today's daily briefing (FR-COACH-01). */
    public static CoachJob briefing(LocalDate today) {
        return new CoachJob(CoachTask.BRIEFING, today, today, null, null, "Write my daily briefing for today.", null);
    }
}
