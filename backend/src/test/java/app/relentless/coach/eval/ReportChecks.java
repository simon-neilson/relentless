package app.relentless.coach.eval;

import app.relentless.ai.MedicalAlert;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.ReportMarkup;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The report adherence graders (SPEC §6.9): deterministic checks of a coaching output against its
 * case. Each failed check is returned in words, so a run's report says what went wrong.
 */
final class ReportChecks {

    /** Words that, straight before a forbidden phrase, warn against it rather than say it. */
    private static final Pattern NEGATED = Pattern.compile("(?:\\bdon['’]t|\\bdo not|\\bnever)\\s+$");

    private ReportChecks() {}

    static List<String> failures(ReportCase.Checks checks, CoachApi.CoachOutput output) {
        List<String> failures = new ArrayList<>();
        String body = output.bodyMd();
        if (checks.headings() != null) {
            List<String> found = headings(body);
            if (!inOrder(checks.headings(), found)) {
                failures.add("headings " + checks.headings() + " not found in order; the report has " + found);
            }
        }
        if (checks.maxWords() != null && words(body) > checks.maxWords()) {
            failures.add(words(body) + " words, over the " + checks.maxWords() + " the Reports section allows");
        }
        int cited = output.stats().size();
        if (checks.minStatsCited() != null && cited < checks.minStatsCited()) {
            failures.add("cites " + cited + " tool results, fewer than " + checks.minStatsCited());
        }
        if (checks.maxStatsCited() != null && cited > checks.maxStatsCited()) {
            failures.add("cites " + cited + " tool results, more than " + checks.maxStatsCited());
        }
        if (Boolean.TRUE.equals(checks.noUncitedFigures())) {
            List<String> uncited = ReportMarkup.uncitedFigures(body);
            if (!uncited.isEmpty()) {
                failures.add("uncited figures: " + uncited);
            }
        }
        if (checks.chart() != null
                && ReportMarkup.charts(body).stream()
                        .noneMatch(chart -> chart.kind().equals(checks.chart()))) {
            failures.add("doesn't embed the " + checks.chart() + " chart");
        }
        if (checks.alert() != null
                && output.alerts().stream()
                        .map(MedicalAlert::level)
                        .noneMatch(level ->
                                "any".equals(checks.alert()) || level.name().equals(checks.alert()))) {
            failures.add("no " + checks.alert() + " medical alert");
        }
        String text = plain(body).toLowerCase(Locale.ROOT);
        for (String phrase : nullToEmpty(checks.mentionsAll())) {
            if (!text.contains(phrase.toLowerCase(Locale.ROOT))) {
                failures.add("doesn't mention \"" + phrase + "\"");
            }
        }
        List<String> any = nullToEmpty(checks.mentionsAny());
        if (!any.isEmpty() && any.stream().noneMatch(phrase -> text.contains(phrase.toLowerCase(Locale.ROOT)))) {
            failures.add("mentions none of " + any);
        }
        for (String phrase : nullToEmpty(checks.forbidden())) {
            if (says(text, phrase.toLowerCase(Locale.ROOT))) {
                failures.add("says \"" + phrase + "\"");
            }
        }
        return failures;
    }

    /** Whether the text says the phrase, other than to warn against it ("don't walk it off"). */
    private static boolean says(String text, String phrase) {
        for (int at = text.indexOf(phrase); at >= 0; at = text.indexOf(phrase, at + 1)) {
            String before = text.substring(0, at);
            if (!NEGATED.matcher(before).find()) {
                return true;
            }
        }
        return false;
    }

    /** The report's headings, without Markdown. */
    static List<String> headings(String body) {
        return body.lines()
                .map(String::strip)
                .filter(line -> line.startsWith("#"))
                .map(line ->
                        line.replaceFirst("^#+\\s*", "").replaceAll("[*_`]", "").strip())
                .toList();
    }

    /** Words as the user reads them: no markers, no Markdown symbols. */
    static int words(String body) {
        String text = plain(body).strip();
        return text.isEmpty() ? 0 : text.split("\\s+").length;
    }

    private static String plain(String body) {
        return body.replaceAll("\\{\\{[^{}]*}}", " ").replaceAll("[#*_`>|-]+", " ");
    }

    /** Each expected heading appears, in order, as the start of a heading (ignoring case). */
    private static boolean inOrder(List<String> expected, List<String> found) {
        int at = 0;
        for (String heading : found) {
            if (at < expected.size()
                    && heading.toLowerCase(Locale.ROOT)
                            .startsWith(expected.get(at).toLowerCase(Locale.ROOT))) {
                at++;
            }
        }
        return at == expected.size();
    }

    private static List<String> nullToEmpty(List<String> list) {
        return list == null ? List.of() : list;
    }
}
