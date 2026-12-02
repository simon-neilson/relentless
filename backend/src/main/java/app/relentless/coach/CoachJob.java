package app.relentless.coach;

import app.relentless.coach.prompt.PromptAssembler;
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

    /** The longest category line the coach is given; the person writes it (FR-TRN-41). */
    static final int MAX_BRIEF = 1000;

    /** The review of a session just finished, with no category to go by (FR-COACH-03). */
    public static CoachJob sessionReview(UUID sessionId, LocalDate today) {
        return sessionReview(sessionId, today, null, null, false);
    }

    /**
     * The review of a session just finished (FR-COACH-03), as its category says (FR-TRN-41).
     *
     * @param category the category's name, or null
     * @param brief how the coach treats its sessions, in the person's words, or null
     * @param clinicianPlan the session follows a plan a clinician set, which the review never
     *     proposes changing (FR-TRN-43)
     */
    public static CoachJob sessionReview(
            UUID sessionId, LocalDate today, String category, String brief, boolean clinicianPlan) {
        StringBuilder message =
                new StringBuilder("I've just finished a session. Review it. Its id is " + sessionId + ".");
        if (category != null) {
            String line = brief == null ? "" : brief.strip();
            if (line.length() > MAX_BRIEF) {
                line = line.substring(0, MAX_BRIEF);
            }
            message.append("\n\n<session_category name=\"")
                    .append(PromptAssembler.escape(category))
                    .append("\">\n")
                    .append(PromptAssembler.escapeBody(line))
                    .append("\n</session_category>");
        }
        if (clinicianPlan) {
            message.append("\n\n<clinician_plan>This session follows a plan a clinician set.</clinician_plan>");
        }
        return new CoachJob(CoachTask.SESSION_REVIEW, today, today, sessionId, null, message.toString(), null);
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

    /**
     * A question about one Show the working figure (FR-TRD-11), on its own or following up an earlier
     * answer about it. The message names the figure and its day for the coach to fetch the working.
     *
     * @param figure the figure, as the sheet names it, such as {@code bmr.estimate}
     * @param date the day the sheet shows
     * @param thread the first answer of the conversation, or null for a new one
     * @param followUpOf the answer being followed up, or null
     */
    public static CoachJob workingQuestion(
            String figure, LocalDate date, String question, UUID thread, UUID followUpOf) {
        String message = "<working_figure figure=\"" + PromptAssembler.escape(figure) + "\" date=\"" + date + "\"/>\n\n"
                + question;
        return new CoachJob(CoachTask.WORKING_ASK, date, date, thread, question, message, followUpOf);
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
