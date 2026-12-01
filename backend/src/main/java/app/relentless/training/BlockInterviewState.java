package app.relentless.training;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything a block interview holds (FR-TRN-31 to FR-TRN-36), stored as one encrypted JSON
 * document: the brief the coach was given, the choices it made and the questions it asked with
 * their answers, and every version of the drafted block.
 *
 * @param fromBlockId the block the interview started from, such as the one just finished; null for
 *     the latest
 * @param fromBlockName that block's name when the interview started
 * @param brief what the coach was given: the person's context and the brief about their training,
 *     built once at the start
 * @param refs the exercises the coach may use, by the short reference it was given
 * @param facts the figures the server works with: never worked out by the coach (P2)
 * @param items the choices already made ("Here's what I'll go with"), then the questions
 * @param drafts every version of the block, oldest first
 */
record BlockInterviewState(
        UUID fromBlockId,
        String fromBlockName,
        String brief,
        List<Ref> refs,
        Facts facts,
        List<Item> items,
        List<Draft> drafts) {

    BlockInterviewState {
        refs = refs == null ? List.of() : List.copyOf(refs);
        items = items == null ? new ArrayList<>() : new ArrayList<>(items);
        drafts = drafts == null ? new ArrayList<>() : new ArrayList<>(drafts);
    }

    /**
     * An exercise the coach may plan.
     *
     * @param ref what the coach calls it: "L12" for one in the person's library, "c:bench_press" for
     *     a starter exercise
     * @param exerciseId the library exercise; null for a starter one not yet in the library
     * @param catalogKey the starter exercise's key; null for the person's own
     * @param groups each muscle group it trains, with its share of a set: 1 for a primary muscle, the
     *     secondary weight otherwise
     * @param inLastBlock it's in the block the interview builds on
     */
    record Ref(
            String ref,
            UUID exerciseId,
            String catalogKey,
            String name,
            String equipment,
            int defaultRestSeconds,
            Map<String, Double> groups,
            boolean inLastBlock) {}

    /**
     * @param daysPerWeek days trained a week over the last 8 full weeks; null with no data
     * @param sessionMinutes the median length of the last 10 finished sessions; null with none
     * @param groupSets weekly sets by muscle group key, averaged over the last 4 full weeks
     * @param groupNames each muscle group's name, in the usual order
     * @param setSeconds how long a set takes, for a session's length (FR-TRN-34)
     */
    record Facts(
            Double daysPerWeek,
            Integer sessionMinutes,
            Map<String, Double> groupSets,
            Map<String, String> groupNames,
            int setSeconds) {}

    enum ItemKind {
        ASSUMPTION,
        QUESTION
    }

    /**
     * A choice the coach made, or a question it asks, each with an answer already picked.
     *
     * @param key what it's about: purpose, days, minutes, weeks, focus, avoid, change and so on
     * @param label for a choice, what it's about in a few words ("Days a week")
     * @param prompt the question, as it's asked when the person changes or answers it
     * @param source for a choice, where it came from ("Your goals")
     * @param type single_choice, multiple_choice, number, short_text or yes_no
     * @param answer the person's answer; null while the default stands
     */
    record Item(
            String id,
            ItemKind kind,
            String key,
            String label,
            String prompt,
            String why,
            String source,
            String type,
            List<Option> options,
            String unit,
            Double min,
            Double max,
            boolean optional,
            Answer defaultAnswer,
            Answer answer) {

        Item withAnswer(Answer given) {
            return new Item(
                    id,
                    kind,
                    key,
                    label,
                    prompt,
                    why,
                    source,
                    type,
                    options,
                    unit,
                    min,
                    max,
                    optional,
                    defaultAnswer,
                    given);
        }

        /** The answer that counts: the person's, else the default. */
        Answer effective() {
            return answer != null ? answer : defaultAnswer;
        }
    }

    record Option(String value, String label) {}

    /**
     * @param text a short text answer, or words given instead of a choice ("Tell the coach")
     * @param choices option values picked
     */
    record Answer(String text, List<String> choices, Double number, Boolean yes) {}

    /**
     * One version of the block.
     *
     * @param request what the person asked to change for this version; null for a first draft
     * @param question a question the coach asked back about the request; empty for none
     */
    record Draft(
            int version,
            String purpose,
            String name,
            int weeks,
            List<DraftSession> sessions,
            List<String> why,
            List<String> changed,
            String question,
            String request) {}

    record DraftSession(String name, List<DraftExercise> exercises) {}

    /**
     * @param sets 0 for the role's
     * @param repMin 0 for the role's
     * @param repMax 0 for the role's
     * @param restSeconds -1 for the role's
     */
    record DraftExercise(String ref, String role, int sets, int repMin, int repMax, int restSeconds, String note) {}
}
