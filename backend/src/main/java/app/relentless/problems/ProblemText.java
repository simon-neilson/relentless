package app.relentless.problems;

import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Takes anything that could be health data or a person's words out of a problem report (SPEC
 * FR-ADM-15): numbers become {@code #}, quoted text {@code "…"}, email addresses {@code @} and ids
 * {@code {id}}. The apps do the same before they send; this is the server doing it again, so a
 * report never depends on an app getting it right.
 */
public final class ProblemText {

    static final int SCREEN_MAX = 120;
    static final int DETAIL_MAX = 300;
    static final int STACK_MAX = 4000;
    static final int BUILD_MAX = 64;

    /** The most of a screen or route that is read: the API takes at most 500 characters. */
    static final int ROUTE_INPUT_MAX = 500;

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern LONG_HEX = Pattern.compile("\\b[0-9a-fA-F]{16,}\\b");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"\\n]*\"|“[^”\\n]*”|‘[^’\\n]*’|'[^'\\n]*'");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)*");
    /** In a stack, a number after a colon is a line or column, not a value, so it stays. */
    private static final Pattern STACK_NUMBER = Pattern.compile("(?<![:#\\d])\\d+(?:[.,]\\d+)*");
    /** A path segment that is all digits, or holds an id once ids are taken out. */
    private static final Pattern ID_SEGMENT = Pattern.compile("/(?:\\d+(?:[.,]\\d+)*|\\{id\\})(?=/|$)");

    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T?[\\d:.]*Z?");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");
    private static final Pattern SAFE_BUILD = Pattern.compile("[^A-Za-z0-9.+_ :/-]");

    private ProblemText() {}

    /** A message or detail: one line, no numbers, quotes, emails or ids. */
    public static String detail(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String out = common(text).replace('\n', ' ');
        out = NUMBER.matcher(out).replaceAll("#");
        return cut(out.replaceAll("\\s+", " ").trim(), DETAIL_MAX);
    }

    /** Code locations: line and column numbers stay, every other number goes. */
    public static String stack(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String out = common(text);
        out = STACK_NUMBER.matcher(out).replaceAll("#");
        return cut(out.strip(), STACK_MAX);
    }

    /**
     * A screen or an API route: the path only, with ids and number segments as {@code {id}} and dates
     * as {@code {date}}, never a query string or a fragment. Digits inside a word, such as {@code v1},
     * stay.
     */
    public static String route(@Nullable String text) {
        if (text == null) {
            return "";
        }
        // Bounded before any pattern runs, so no input can make one slow.
        String path = text.length() > ROUTE_INPUT_MAX ? text.substring(0, ROUTE_INPUT_MAX) : text;
        path = path.strip();
        int cut = indexOfAny(path, '?', '#');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        path = UUID_TEXT.matcher(path).replaceAll("{id}");
        path = LONG_HEX.matcher(path).replaceAll("{id}");
        path = EMAIL.matcher(path).replaceAll("@");
        path = DATE.matcher(path).replaceAll("{date}");
        path = ID_SEGMENT.matcher(path).replaceAll("/{id}");
        path = CONTROL.matcher(path).replaceAll("").replaceAll("\\s+", "");
        return cut(path, SCREEN_MAX);
    }

    /** A build label, such as {@code 0.1.0+29411234 a1b2c3d}: letters, digits and a few marks only. */
    public static String build(@Nullable String text) {
        if (text == null) {
            return "";
        }
        return cut(SAFE_BUILD.matcher(text.strip()).replaceAll(""), BUILD_MAX);
    }

    /** An HTTP method, upper case, or empty if it isn't one. */
    public static String method(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String method = text.strip().toUpperCase(Locale.ROOT);
        return method.matches("GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS") ? method : "";
    }

    private static String common(String text) {
        String out = CONTROL.matcher(text).replaceAll(" ");
        out = EMAIL.matcher(out).replaceAll("@");
        out = UUID_TEXT.matcher(out).replaceAll("{id}");
        out = LONG_HEX.matcher(out).replaceAll("{id}");
        return QUOTED.matcher(out).replaceAll(m -> {
            char open = m.group().charAt(0);
            char close = m.group().charAt(m.group().length() - 1);
            return java.util.regex.Matcher.quoteReplacement(open + "…" + close);
        });
    }

    private static int indexOfAny(String text, char a, char b) {
        int i = text.indexOf(a);
        int j = text.indexOf(b);
        if (i < 0) {
            return j;
        }
        return j < 0 ? i : Math.min(i, j);
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
