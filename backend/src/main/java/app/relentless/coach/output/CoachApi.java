package app.relentless.coach.output;

import app.relentless.ai.MedicalAlert;
import app.relentless.coach.CoachTask;
import app.relentless.coach.tools.StatRef;
import app.relentless.coach.usage.UsageApi;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response shapes for the coach's endpoints (SPEC §8.5). */
public final class CoachApi {

    private CoachApi() {}

    /**
     * A briefing, review, answer or reaction from the coach.
     *
     * @param periodStart first day it covers, in the user's timezone
     * @param periodEnd last day it covers
     * @param subjectId the gym session a session review is about, or the thread an answer belongs to
     * @param question the question asked, for an answer
     * @param bodyMd Markdown with markers: {{stat:s1}} after a figure cites stats[s1]; {{ctx:type}} cites a
     *     context section; {{chart:body-energy from=… to=…}} on its own line embeds that chart
     * @param stats the figures the text cites (FR-COACH-06)
     * @param alerts prompts to seek medical care, shown first (FR-COACH-08)
     * @param charts the charts the text embeds, in order
     * @param proposals context edits and targets the coach proposed, awaiting you (FR-CTX-06, FR-CTX-08)
     * @param uncitedFigures figures the coach couldn't back with a tool result; the app marks them
     * @param failure why it couldn't be written, when status is FAILED
     * @param finishedAt when it was written
     * @param staleAt when the apps start showing it as old (the {@code coach.staleAfterHours}
     *     setting after it was written); null for an output that doesn't go out of date, such as a
     *     session review, or one not ready
     */
    public record CoachOutput(
            UUID id,
            CoachTask task,
            CoachOutputStatus status,
            LocalDate periodStart,
            LocalDate periodEnd,
            @Schema(nullable = true) UUID subjectId,
            @Schema(nullable = true) String question,
            String bodyMd,
            List<StatRef> stats,
            List<MedicalAlert> alerts,
            List<ReportMarkup.EmbeddedChart> charts,
            List<UUID> proposals,
            List<String> uncitedFigures,
            @Schema(nullable = true) String failure,
            Instant startedAt,
            @Schema(nullable = true) Instant finishedAt,
            @Schema(nullable = true) Instant staleAt) {}

    /**
     * An output in a list.
     *
     * @param title the question, for an answer; otherwise its first heading, or the start of its first line
     */
    public record CoachOutputSummary(
            UUID id,
            CoachTask task,
            LocalDate periodStart,
            LocalDate periodEnd,
            @Schema(nullable = true) UUID subjectId,
            String title,
            boolean hasAlert,
            Instant startedAt) {}

    /** @param outputs newest first */
    public record CoachOutputsResponse(List<CoachOutputSummary> outputs) {}

    /**
     * A question for the coach (FR-COACH-05).
     *
     * @param followUpOf an earlier answer this follows up, to carry on that conversation
     */
    public record QuestionRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000)
            String question,

            @Schema(nullable = true) UUID followUpOf) {}

    /**
     * Something just logged, for the coach to react to (FR-COACH-02).
     *
     * @param logged what was logged, in plain words, such as "2 flat whites and a banana, 9:10 am"
     * @param date the day it was logged for; today if left out
     */
    public record FeedbackRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000)
            String logged,

            @Schema(nullable = true) LocalDate date) {}

    /** Whether coaching can run for the user right now. */
    public enum Availability {
        /** AI features are on. */
        AVAILABLE,
        /** The user hasn't agreed to AI processing (FR-DATA-04). */
        AI_CONSENT_NEEDED,
        /** This month's AI budget is used up (FR-SET-04). */
        BUDGET_PAUSED
    }

    /**
     * Today's briefing (FR-COACH-01).
     *
     * @param date today, in the user's timezone
     * @param briefing the newest briefing for today: ready, being written, or failed; null if none
     *     has been started, and the app then asks for one
     * @param availability whether a briefing can be written now
     * @param budget where this month's AI budget stands
     */
    public record TodayBriefing(
            LocalDate date,
            @Schema(nullable = true) CoachOutput briefing,
            Availability availability,
            UsageApi.BudgetStatus budget) {}
}
