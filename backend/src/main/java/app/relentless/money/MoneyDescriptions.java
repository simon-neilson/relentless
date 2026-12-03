package app.relentless.money;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Clean descriptions (FR-MON-07). Anything that looks like a card or account number, a run of 8 or
 * more digits that may be broken by spaces or dashes, is masked to its last four digits before it's
 * saved, shown or sent anywhere, so a full number is never stored (§9.1).
 */
final class MoneyDescriptions {

    private static final Pattern NUMBER = Pattern.compile("(?<![\\d])\\d(?:[ -]?\\d){7,}(?![\\d])");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    /** Dates and times a bank adds to a description, with any label before them. */
    private static final Pattern DATES = Pattern.compile(
            "(?i)(?:\\b(?:value\\s+date|date|on)\\s*:?\\s*)?\\b\\d{1,2}[/.-]\\d{1,2}(?:[/.-]\\d{2,4})?\\b"
                    + "|\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b");
    /** A reference or receipt number and its label. */
    private static final Pattern REFERENCES = Pattern.compile(
            "(?i)\\b(?:ref(?:erence)?|receipt|rcpt|trace|txn|id)\\b\\s*(?:no\\.?|number)?\\s*[:#]?\\s*[A-Z0-9·-]*\\d[A-Z0-9·-]*");

    private static final Pattern EDGES = Pattern.compile("^[\\s,;:./-]+|[\\s,;:./-]+$");
    static final int MAX_LENGTH = 300;

    private MoneyDescriptions() {}

    /**
     * A bank's description cleaned (FR-MON-07): numbers masked, and dates, times and references
     * stripped, so what's left is the payee. Null when nothing is left.
     */
    static @Nullable String clean(@Nullable String text) {
        String masked = mask(text);
        if (masked == null) {
            return null;
        }
        String stripped = REFERENCES.matcher(masked).replaceAll(" ");
        stripped = DATES.matcher(stripped).replaceAll(" ");
        stripped = SPACES.matcher(stripped).replaceAll(" ");
        stripped = EDGES.matcher(stripped).replaceAll("");
        return stripped.isEmpty() ? masked : stripped;
    }

    /** The text with every long number masked, spaces tidied, and cut to {@link #MAX_LENGTH}. */
    static @Nullable String mask(@Nullable String text) {
        if (text == null) {
            return null;
        }
        Matcher m = NUMBER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String digits = m.group().replaceAll("[^0-9]", "");
            m.appendReplacement(out, Matcher.quoteReplacement("··" + digits.substring(digits.length() - 4)));
        }
        m.appendTail(out);
        String tidy = SPACES.matcher(out).replaceAll(" ").strip();
        if (tidy.isEmpty()) {
            return null;
        }
        return tidy.length() > MAX_LENGTH ? tidy.substring(0, MAX_LENGTH) : tidy;
    }
}
