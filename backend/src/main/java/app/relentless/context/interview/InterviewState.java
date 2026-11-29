package app.relentless.context.interview;

import app.relentless.context.targets.TargetProposal;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything an interview has said and heard, stored as JSON on {@link Interview}. The app builds
 * each request to Claude from it afresh, so going back to revise an answer is simply dropping the
 * last turn (FR-INT-04).
 *
 * @param turns the questions asked and how each was answered, oldest first
 * @param pending the question waiting for an answer; null when there is none
 * @param message the coach's latest words to the person, shown above the question; may be empty
 * @param closedItems items the person ended with That's enough, Skip or Not relevant, or whose
 *     follow-up budget ran out: no more questions about them
 * @param readyToDraft Claude has nothing more to ask
 * @param draft the drafted section, once the person asks for it
 */
public record InterviewState(
        List<Turn> turns,
        Question pending,
        String message,
        List<String> closedItems,
        boolean readyToDraft,
        Draft draft) {

    static InterviewState empty() {
        return new InterviewState(List.of(), null, "", List.of(), false, null);
    }

    InterviewState withTurns(List<Turn> turns) {
        return new InterviewState(turns, pending, message, closedItems, readyToDraft, draft);
    }

    InterviewState withPending(Question pending, String message, boolean readyToDraft) {
        return new InterviewState(turns, pending, message, closedItems, readyToDraft, draft);
    }

    InterviewState withClosed(String itemKey) {
        if (itemKey == null || closedItems.contains(itemKey)) {
            return this;
        }
        List<String> closed = new ArrayList<>(closedItems);
        closed.add(itemKey);
        return new InterviewState(turns, pending, message, closed, readyToDraft, draft);
    }

    InterviewState withDraft(Draft draft) {
        return new InterviewState(turns, null, message, closedItems, readyToDraft, draft);
    }

    /** How a question was answered. */
    public enum AnswerKind {
        ANSWERED,
        SKIPPED,
        NOT_RELEVANT,
        /** That's enough: the person ended the item. */
        ENOUGH
    }

    /**
     * @param answer the answer in words, as the person gave it; empty unless {@code kind} is ANSWERED
     */
    public record Turn(Question question, AnswerKind kind, String answer) {}

    /**
     * A question with the input best suited to it (FR-INT-02).
     *
     * @param id unique within the interview, so an answer can't land on the wrong question
     * @param itemKey the checklist item it's about; null for a general question
     * @param type single_choice, multiple_choice, number, range, date, date_range, yes_no,
     *     short_text, long_text or list
     * @param options for the choice types
     * @param fields for a list: the parts of each row, such as name, dose and timing
     * @param followUp it follows up an earlier answer about the same item (FR-INT-03)
     */
    public record Question(
            String id,
            String itemKey,
            String type,
            String prompt,
            String why,
            List<Option> options,
            String unit,
            Double min,
            Double max,
            List<String> fields,
            boolean followUp) {}

    public record Option(String value, String label) {}

    /**
     * The drafted section (FR-INT-06).
     *
     * @param bodyMd the section text, in the person's words, as Markdown
     * @param covered what the interview covered, in a sentence or two
     * @param missing what's still missing, in a sentence or two; empty if nothing is
     * @param targets proposed derived targets, which follow once the text is approved (FR-CTX-06)
     */
    public record Draft(String bodyMd, String covered, String missing, List<TargetProposal> targets) {}
}
