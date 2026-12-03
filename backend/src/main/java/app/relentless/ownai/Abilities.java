package app.relentless.ownai;

/**
 * What one model of a person's own AI showed it can do in the check (FR-OWN-03).
 *
 * @param answers it replied
 * @param tools it called a tool correctly ("Uses your data")
 * @param images it read an image ("Reads photos")
 * @param structured it held an answer to a JSON schema ("Structured answers")
 */
public record Abilities(boolean answers, boolean tools, boolean images, boolean structured) {

    /** Before a model is checked, nothing is assumed beyond replying. */
    static final Abilities UNCHECKED = new Abilities(true, false, false, false);
}
