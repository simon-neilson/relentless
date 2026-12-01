package app.relentless.training;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/block-interviews} (FR-TRN-31 to FR-TRN-38). */
public final class BlockInterviewApi {

    static final int MAX_TEXT = 1000;

    private BlockInterviewApi() {}

    /** @param fromBlockId build on this block, such as the one just finished; left out, the latest */
    public record StartBlockInterviewRequest(UUID fromBlockId) {}

    /**
     * An answer to one of the coach's choices or questions. Fill in the field that suits its type.
     *
     * @param itemId the choice or question being answered
     * @param text for short_text, or words in place of a choice ("Tell the coach")
     * @param choices the option values picked, for single_choice and multiple_choice
     * @param number for number
     * @param yes for yes_no
     */
    public record BlockInterviewAnswerRequest(
            @NotBlank @Size(max = 10) String itemId,
            @Size(max = MAX_TEXT) String text,
            @Size(max = 20) List<@Size(max = 80) String> choices,
            BigDecimal number,
            Boolean yes) {}

    /** @param text what to change, in the person's words */
    public record RefineBlockRequest(
            @NotBlank @Size(max = MAX_TEXT) String text) {}

    public record BlockInterviewOption(String value, String label) {}

    /** An answer, as given or as the coach picked it. */
    public record BlockInterviewAnswer(
            @Schema(nullable = true) String text,
            List<String> choices,
            @Schema(nullable = true) Double number,
            @Schema(nullable = true) Boolean yes) {}

    /**
     * One of the coach's choices ("Here's what I'll go with") or questions, with an answer already
     * picked (FR-TRN-33).
     *
     * @param kind ASSUMPTION or QUESTION
     * @param label for a choice, what it's about ("Days a week"); empty for a question
     * @param source for a choice, where it came from ("Your goals"); empty for a question
     * @param type single_choice, multiple_choice, number, short_text or yes_no
     * @param answer the answer that counts: the person's, else the default
     * @param answerText that answer in words, as the card shows it
     * @param answered the person answered it, rather than leaving the default
     */
    public record BlockInterviewItem(
            String id,
            String kind,
            String label,
            String prompt,
            String why,
            String source,
            String type,
            List<BlockInterviewOption> options,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) Double min,
            @Schema(nullable = true) Double max,
            boolean optional,
            BlockInterviewAnswer answer,
            String answerText,
            boolean answered) {}

    /**
     * An exercise in a drafted session, with the sets, reps and rest its role gives it.
     *
     * @param exerciseId null for a starter exercise that joins the library when the block is used
     * @param role main, secondary, isolation or other
     * @param restSeconds the rest it will have: its role's, or the exercise's own
     * @param isNew it isn't in the block this one builds on
     */
    public record BlockInterviewExercise(
            @Schema(nullable = true) UUID exerciseId,
            String name,
            String role,
            int sets,
            int repMin,
            int repMax,
            int restSeconds,
            boolean isNew,
            String note) {}

    /** @param minutes its estimated length: every set takes a set's time plus its rest (FR-TRN-34) */
    public record BlockInterviewSession(String name, int minutes, List<BlockInterviewExercise> exercises) {}

    /**
     * Weekly sets for a muscle group in the draft, against the last 4 full weeks.
     *
     * @param lastWeeks the weekly average over the last 4 full weeks; null with nothing logged
     */
    public record BlockInterviewGroupSets(
            String groupKey,
            String name,
            double sets,
            @Schema(nullable = true) Double lastWeeks) {}

    /**
     * A version of the drafted block (FR-TRN-35).
     *
     * @param why at most three lines tying it to the person's goals and answers
     * @param changed for a refinement, what changed in one or two lines; empty for a first draft
     * @param question a question the coach asked back about the last request; empty for none
     * @param request what the person asked to change for this version; empty for a first draft
     */
    public record BlockInterviewDraft(
            int version,
            String name,
            int weeks,
            String purpose,
            List<BlockInterviewSession> sessions,
            List<String> why,
            List<String> changed,
            String question,
            String request,
            List<BlockInterviewGroupSets> groups) {}

    /**
     * A block interview and where it's got to.
     *
     * @param fromBlockName the block it builds on; null when there's none
     * @param assumptions the choices already made, each changeable
     * @param questions the questions still to ask or already answered, in order
     * @param nextQuestionId the first question the person hasn't answered; null when there's none
     * @param draft the latest version of the block; null before the first draft
     * @param canUndo there's an earlier version to go back to
     */
    public record BlockInterviewView(
            UUID id,
            String status,
            @Schema(nullable = true) String fromBlockName,
            List<BlockInterviewItem> assumptions,
            List<BlockInterviewItem> questions,
            @Schema(nullable = true) String nextQuestionId,
            @Schema(nullable = true) BlockInterviewDraft draft,
            boolean canUndo,
            Instant updatedAt) {}

    /** @param interview the interview still open, to carry on with; null when there's none */
    public record CurrentBlockInterviewResponse(
            @Schema(nullable = true) BlockInterviewView interview) {}
}
