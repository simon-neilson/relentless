package app.relentless.context.interview;

import app.relentless.context.CoverageApi;
import app.relentless.context.interview.InterviewState.AnswerKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context/interviews}. */
public final class InterviewApi {

    static final int MAX_TEXT = 4000;

    private InterviewApi() {}

    /** @param itemKey re-interview only this checklist item (FR-INT-09); leave out for the whole section */
    public record StartInterviewRequest(
            @Pattern(regexp = "^[a-z][a-z0-9_]{0,39}$") String itemKey) {}

    /**
     * An answer to the pending question. Fill in the field that suits the question's type; the
     * others are left out.
     *
     * @param questionId the question being answered, so an answer can't land on the wrong one
     * @param text for short_text and long_text, or an "Other" answer to a choice
     * @param choices the option values picked, for single_choice and multiple_choice
     * @param number for number, and the low end of a range
     * @param numberHigh the high end of a range
     * @param date for date, and the start of a date_range
     * @param dateTo the end of a date_range
     * @param yes for yes_no
     * @param rows for list: one line per row, its parts separated by " · "
     */
    public record AnswerRequest(
            @NotBlank String questionId,
            @Size(max = MAX_TEXT) String text,
            @Size(max = 20) List<@Size(max = 80) String> choices,
            BigDecimal number,
            BigDecimal numberHigh,
            LocalDate date,
            LocalDate dateTo,
            Boolean yes,
            @Size(max = 30) List<@Size(max = 300) String> rows) {}

    /** One of the controls that are always there (FR-INT-04). */
    public enum Control {
        /** Pass over this question for now. */
        SKIP,
        /** The question's item doesn't apply. */
        NOT_RELEVANT,
        /** End the question's item: no more about it. */
        ENOUGH,
        /** Go back and change the last answer. */
        BACK,
        /** Put the interview aside to resume later. */
        PAUSE,
        /** Carry on with a paused interview, from where it stopped. */
        RESUME
    }

    /** @param questionId the pending question, for SKIP, NOT_RELEVANT and ENOUGH */
    public record ControlRequest(@NotNull Control control, String questionId) {}

    /**
     * The person's edited draft, to save as the section's text (FR-INT-06).
     *
     * @param activate make the section active, so the coach uses it
     * @param targets the positions, in the draft's list, of the proposed targets to keep; they're
     *     added as proposals to confirm on the targets screen (FR-CTX-06)
     */
    public record ApproveRequest(
            @NotNull @Size(max = app.relentless.context.ContextApi.MAX_BODY)
            String bodyMd,

            boolean activate,
            @Size(max = 20) List<Integer> targets) {}

    /**
     * A question with the input best suited to it (FR-INT-02).
     *
     * @param type single_choice, multiple_choice, number, range, date, date_range, yes_no,
     *     short_text, long_text or list
     * @param itemKey the checklist item it's about; null for a general question
     * @param itemLabel that item's label; null for a general question
     * @param options for single_choice and multiple_choice
     * @param fields for list: the parts of each row, such as name, dose and timing
     * @param followUp it follows up an earlier answer (FR-INT-03)
     */
    public record QuestionView(
            String id,
            String type,
            String prompt,
            String why,
            @Schema(nullable = true) String itemKey,
            @Schema(nullable = true) String itemLabel,
            List<OptionView> options,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) Double min,
            @Schema(nullable = true) Double max,
            List<String> fields,
            boolean followUp) {}

    public record OptionView(String value, String label) {}

    /** One question asked and how it was answered. */
    public record TurnView(
            String prompt, @Schema(nullable = true) String itemKey, AnswerKind kind, String answer) {}

    /** A target the draft proposes. */
    public record DraftTarget(int position, String summary, String rationale) {}

    /**
     * The section the interview wrote (FR-INT-06).
     *
     * @param covered what the section now covers
     * @param missing what's still missing; empty if nothing is
     */
    public record InterviewDraft(String bodyMd, String covered, String missing, List<DraftTarget> targets) {}

    /**
     * An interview and where it's got to.
     *
     * @param message the coach's latest words, shown above the question; empty for none
     * @param question the question waiting for an answer; null when there's none
     * @param readyToDraft the coach has nothing more to ask, so the next step is the draft
     * @param canGoBack there's an earlier answer to change
     * @param coverage the section's checklist as it stands now (FR-INT-05)
     * @param draft once finished: the section's text as saved, with what's covered and what's
     *     missing
     * @param followUpBudget follow-ups allowed per checklist item (FR-INT-03)
     */
    public record InterviewView(
            UUID id,
            UUID sectionId,
            String sectionTitle,
            InterviewStatus status,
            @Schema(nullable = true) String focusItemKey,
            String message,
            @Schema(nullable = true) QuestionView question,
            boolean readyToDraft,
            boolean canGoBack,
            List<TurnView> turns,
            CoverageApi.SectionCoverage coverage,
            @Schema(nullable = true) InterviewDraft draft,
            int followUpBudget,
            Instant updatedAt) {}

    /** An interview that's still open, for resuming. */
    public record InterviewSummary(
            UUID id,
            UUID sectionId,
            String sectionTitle,
            InterviewStatus status,
            @Schema(nullable = true) String focusItemKey,
            int answered,
            Instant updatedAt) {}

    /** @param interviews open interviews, the most recently used first */
    public record InterviewsResponse(List<InterviewSummary> interviews) {}
}
