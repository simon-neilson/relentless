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
    static final int MAX_LENGTH = 300;

    private MoneyDescriptions() {}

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
