package app.relentless.coach.output;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The markers coaching text carries, and the check that every figure in it is cited (FR-COACH-06).
 *
 * <ul>
 *   <li>{@code {{stat:s1}}} after a figure cites the tool result it came from; several ids can be
 *       given, as {@code {{stat:s1,s2}}}.
 *   <li>{@code {{ctx:nutrition}}} cites a figure quoted from a context section.
 *   <li>{@code {{chart:body-energy from=2026-11-01 to=2026-11-28}}}, on a line of its own, embeds a
 *       live chart (FR-COACH-01, FR-COACH-04).
 *   <li>{@code {{preview:bmr.windowDays=21|Days it looks back|7}}}, on a line of its own, is a
 *       Preview button for a setting change the coach offers about a Show the working figure, with the
 *       setting's plain name and its value now (FR-TRD-11).
 * </ul>
 *
 * <p>A figure is a number about the user's data. Dates, times, years, list numbering, headings,
 * structural labels such as "week 3", and emergency phone numbers aren't figures.
 */
public final class ReportMarkup {

    static final Pattern STAT = Pattern.compile("\\{\\{stat:([a-z0-9,\\s]+)}}");
    static final Pattern CTX = Pattern.compile("\\{\\{ctx:([a-z0-9_]+)}}");
    static final Pattern CHART = Pattern.compile("\\{\\{chart:([a-z0-9-]{1,40})([^{}\\n]{0,120})}}");
    static final Pattern PREVIEW = Pattern.compile("[ \\t]*\\{\\{preview:[^{}\\n]*}}[ \\t]*\\n?");
    private static final Pattern ANY_MARKER = Pattern.compile("\\{\\{[^{}]*}}");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}.,])[-−+]?\\d[\\d,]*(?:\\.\\d+)?");

    private static final String MONTH = "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?";
    private static final List<Pattern> NOT_FIGURES = List.of(
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}"),
            Pattern.compile("(?i)\\b\\d{1,2}(?:st|nd|rd|th)?\\s+" + MONTH + "(?:\\s+\\d{4})?"),
            Pattern.compile("(?i)\\b" + MONTH + "\\s+\\d{1,2}(?:st|nd|rd|th)?\\b(?:,?\\s+\\d{4})?"),
            Pattern.compile("\\b\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?\\b"),
            Pattern.compile("(?i)\\b\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)\\b"),
            Pattern.compile("\\b\\d{1,2}:\\d{2}\\b"),
            Pattern.compile("\\b(?:19|20)\\d{2}\\b"),
            Pattern.compile(
                    "(?i)\\b(?:week|day|set|block|session|round|step|phase|zone|level|part|type|stage|grade)\\s+\\d+\\b"),
            // A window's length names a period, as in "your 7-day trend", not a measurement.
            Pattern.compile("(?i)\\b\\d+-(?:day|week|month)(?=\\s+(?:trend|average|mean|window|total|rolling))"),
            Pattern.compile("\\b000\\b"),
            Pattern.compile("\\b13\\s?11\\s?14\\b"));
    /** Words that join two figures into one, as in "1,950 to 2,100" or "8 reps at 98.2 kg". */
    private static final Pattern JOINER =
            Pattern.compile("(?i)^\\s*[\\p{L}%]*\\.?\\s*(?:–|—|-|to|and|or|/|×|x|of|at|vs\\.?|versus|from)\\s*$");

    private static final Pattern CLAUSE_END = Pattern.compile("[.!?](?=\\s|$)|\\n|\\|");
    private static final int MAX_REPORTED = 8;

    private ReportMarkup() {}

    /** A chart the text embeds. */
    public record EmbeddedChart(String kind, LocalDate from, LocalDate to) {}

    /** Every stat id the text cites. */
    public static Set<String> citedStats(String text) {
        Set<String> ids = new LinkedHashSet<>();
        Matcher m = STAT.matcher(text);
        while (m.find()) {
            for (String id : m.group(1).split(",")) {
                if (!id.isBlank()) {
                    ids.add(id.strip());
                }
            }
        }
        return ids;
    }

    /** Every context section type the text cites. */
    public static Set<String> citedContext(String text) {
        Set<String> types = new LinkedHashSet<>();
        Matcher m = CTX.matcher(text);
        while (m.find()) {
            types.add(m.group(1));
        }
        return types;
    }

    public static List<EmbeddedChart> charts(String text) {
        List<EmbeddedChart> charts = new ArrayList<>();
        Matcher m = CHART.matcher(text);
        while (m.find()) {
            charts.add(new EmbeddedChart(m.group(1), param(m.group(2), "from"), param(m.group(2), "to")));
        }
        return charts;
    }

    /** The marker for a Preview button that changes one setting (FR-TRD-11). */
    public static String previewMarker(String key, String value, String name, String current) {
        return "{{preview:" + key + "=" + value + "|" + name.replaceAll("[{}|\\n]", " ") + "|" + current + "}}";
    }

    /**
     * The text without any Preview marker the run didn't issue, so a button only ever offers a change
     * that was checked against the figure's card and the setting's range.
     */
    public static String keepPreviews(String text, Set<String> issued) {
        Matcher m = PREVIEW.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String marker = m.group().strip();
            m.appendReplacement(out, Matcher.quoteReplacement(issued.contains(marker) ? m.group() : ""));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The marker for a chart, for the pipeline to embed one the text left out. */
    public static String chartMarker(String kind, LocalDate from, LocalDate to) {
        return "{{chart:" + kind + " from=" + from + " to=" + to + "}}";
    }

    /** Adds the chart after the text's first paragraph, unless the text already embeds one of its kind. */
    public static String ensureChart(String text, String kind, LocalDate from, LocalDate to) {
        if (charts(text).stream().anyMatch(chart -> chart.kind().equals(kind))) {
            return text;
        }
        String marker = chartMarker(kind, from, to);
        int split = firstParagraphEnd(text);
        if (split < 0) {
            return text.isBlank() ? marker : text.strip() + "\n\n" + marker;
        }
        return text.substring(0, split).stripTrailing() + "\n\n" + marker + "\n\n"
                + text.substring(split).stripLeading();
    }

    /**
     * What's wrong with the text's citations: ids that don't exist, and figures with nothing citing
     * them. Empty when every figure is cited.
     *
     * @param knownStat whether a stat id was fetched in this run
     * @param knownContext whether a context section type was in the prompt
     */
    public static List<String> citationProblems(
            String text, Predicate<String> knownStat, Predicate<String> knownContext) {
        List<String> problems = new ArrayList<>();
        for (String id : citedStats(text)) {
            if (!knownStat.test(id)) {
                problems.add("{{stat:" + id + "}} doesn't match any tool result. Cite only refs that tools returned.");
            }
        }
        for (String type : citedContext(text)) {
            if (!knownContext.test(type)) {
                problems.add("{{ctx:" + type + "}} isn't one of the context sections you were given.");
            }
        }
        List<String> uncited = uncitedFigures(text);
        for (String figure : uncited.subList(0, Math.min(MAX_REPORTED, uncited.size()))) {
            problems.add("This figure has no citation: \"" + figure + "\". Fetch it with a tool and cite it, cite"
                    + " the context it came from, or leave the number out.");
        }
        return problems;
    }

    /** The figures with no citation after them, each shown with a little of the text around it. */
    public static List<String> uncitedFigures(String text) {
        List<String> found = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip();
            if (trimmed.startsWith("#") || CHART.matcher(trimmed).matches()) {
                continue;
            }
            String body = trimmed.replaceFirst("^(?:[-*+]|\\d+[.)])\\s+", "");
            found.addAll(uncitedInLine(body));
        }
        return found;
    }

    private static List<String> uncitedInLine(String line) {
        String masked = mask(line);
        List<int[]> figures = new ArrayList<>();
        Matcher number = NUMBER.matcher(masked);
        while (number.find()) {
            figures.add(new int[] {number.start(), number.end()});
        }
        List<String> uncited = new ArrayList<>();
        for (int i = 0; i < figures.size(); i++) {
            int end = figures.get(i)[1];
            int clauseEnd = clauseEnd(masked, end);
            int next = i + 1 < figures.size() ? figures.get(i + 1)[0] : Integer.MAX_VALUE;
            if (next < clauseEnd && JOINER.matcher(masked.substring(end, next)).matches()) {
                continue; // a range or pair: the citation after the second figure covers both
            }
            int stop = Math.min(clauseEnd, next);
            if (!hasCitation(line.substring(end, Math.min(stop, line.length())))) {
                uncited.add(snippet(line, figures.get(i)[0], end));
            }
        }
        return uncited;
    }

    /** The line with markers and things that aren't figures blanked out, keeping every position. */
    private static String mask(String line) {
        StringBuilder masked = new StringBuilder(line);
        blank(masked, ANY_MARKER.matcher(line), 'M');
        for (Pattern pattern : NOT_FIGURES) {
            blank(masked, pattern.matcher(masked.toString()), ' ');
        }
        return masked.toString();
    }

    private static void blank(StringBuilder text, Matcher matcher, char with) {
        while (matcher.find()) {
            for (int i = matcher.start(); i < matcher.end(); i++) {
                text.setCharAt(i, with);
            }
        }
    }

    private static int clauseEnd(String masked, int from) {
        Matcher end = CLAUSE_END.matcher(masked);
        return end.find(from) ? end.start() : masked.length();
    }

    private static boolean hasCitation(String after) {
        return STAT.matcher(after).find() || CTX.matcher(after).find();
    }

    private static String snippet(String line, int start, int end) {
        int from = Math.max(0, start - 30);
        int to = Math.min(line.length(), end + 20);
        return line.substring(from, to)
                .replaceAll("\\{\\{[^{}]*}}", "")
                .replaceAll("\\s+", " ")
                .strip();
    }

    private static int firstParagraphEnd(String text) {
        String[] blocks = text.split("\n\\s*\n", -1);
        int offset = 0;
        for (String block : blocks) {
            int blockEnd = offset + block.length();
            boolean hasText =
                    block.lines().map(String::strip).anyMatch(line -> !line.isEmpty() && !line.startsWith("#"));
            if (hasText) {
                return blockEnd;
            }
            offset = blockEnd + separatorLength(text, blockEnd);
        }
        return -1;
    }

    private static int separatorLength(String text, int at) {
        int i = at;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i - at;
    }

    private static LocalDate param(String params, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=(\\d{4}-\\d{2}-\\d{2})").matcher(params);
        if (!m.find()) {
            return null;
        }
        try {
            return LocalDate.parse(m.group(1));
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
