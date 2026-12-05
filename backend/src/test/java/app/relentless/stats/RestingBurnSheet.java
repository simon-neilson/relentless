package app.relentless.stats;

import app.relentless.stats.ExplainApi.BmrDay;
import app.relentless.stats.ExplainApi.BmrEquation;
import app.relentless.stats.ExplainApi.BmrScaleRow;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.Step;
import java.util.ArrayList;
import java.util.List;

/**
 * The resting burn sheet as the phone and the web lay it out, in plain text: what a person reads
 * from top to bottom, the pictures as a line each, and then the full working behind its tap. Tests
 * read the copy through this, so they read what a person does.
 */
final class RestingBurnSheet {

    private RestingBurnSheet() {}

    /**
     * What's read first, in the order the sheet lays it out: the figure, how sure it is, why, the one
     * thing to do, and then anything else to know.
     */
    static List<String> answer(Explanation e) {
        BmrWorking b = e.bmr();
        List<String> lines = new ArrayList<>();
        lines.add(header(e, b));
        lines.add(b.about());
        lines.addAll(b.why());
        lines.add("Next: " + b.next());
        b.notes().forEach(note -> lines.add("• " + note));
        return lines;
    }

    /** Everything on the sheet before the full working: the answer, then each picture with its words. */
    static List<String> lines(Explanation e) {
        BmrWorking b = e.bmr();
        List<String> lines = new ArrayList<>(answer(e));
        lines.add("");
        lines.addAll(equation(b.equation()));
        if (b.daysTitle() != null) {
            lines.add("");
            lines.add("[days] " + b.daysTitle() + " " + squares(b.days()));
            b.dayNotes().forEach(note -> lines.add("  " + note));
        }
        if (!b.weighIns().isEmpty()
                || !b.weighInsApart().isEmpty()
                || !b.weighInsLeftOut().isEmpty()) {
            lines.add("");
            lines.add("[weigh-ins] " + b.weighIns().size() + " read"
                    + (b.weighInsApart().isEmpty()
                            ? ""
                            : ", " + b.weighInsApart().size() + " not on the line")
                    + (b.weighInsLeftOut().isEmpty()
                            ? ""
                            : ", " + b.weighInsLeftOut().size() + " left out")
                    + (b.weighInToCheck() == null ? "" : ", 1 to check")
                    + (b.segments().size() > 1 ? ", " + b.segments().size() + " stretches" : ""));
            if (b.weighInsNote() != null) {
                lines.add("  " + b.weighInsNote());
            }
        }
        if (!b.scale().isEmpty()) {
            lines.add("");
            for (BmrScaleRow row : b.scale()) {
                lines.add("[scale] " + row.label() + ": " + Fmt.kcal(row.value())
                        + (row.plusMinus() == null ? "" : " give or take " + Fmt.kcal(row.plusMinus())));
            }
            if (b.movedNote() != null) {
                lines.add("  " + b.movedNote());
            }
            if (b.giveOrTakeNote() != null) {
                lines.add("  " + b.giveOrTakeNote());
            }
        }
        if (b.historyTitle() != null) {
            lines.add("");
            lines.add("[history] " + b.historyTitle());
            if (b.historyNote() != null) {
                lines.add("  " + b.historyNote());
            }
        }
        return lines;
    }

    /** The whole sheet, the full working included. */
    static String text(Explanation e) {
        List<String> lines = new ArrayList<>(lines(e));
        BmrWorking b = e.bmr();
        lines.add("");
        lines.add("See the full working:");
        e.notes().stream()
                .filter(note -> !b.notes().contains(note) && !b.dayNotes().contains(note))
                .forEach(note -> lines.add("• " + note));
        if (!e.formula().isEmpty()) {
            lines.add(e.formula());
            lines.add(e.worked());
        }
        for (Step step : e.steps()) {
            lines.add("  " + step.label() + ": " + Fmt.number(step.value(), places(step))
                    + (step.unit() == null ? "" : " " + step.unit()));
        }
        return String.join("\n", lines);
    }

    static String header(Explanation e, BmrWorking b) {
        if (e.value() == null) {
            return "Resting burn: no figure yet";
        }
        String figure = "Resting burn: " + Fmt.kcal(e.value()) + " kcal a day";
        if (b.flag() != null) {
            return figure + " · " + b.flag();
        }
        if (b.confidenceLabel() == null) {
            return figure;
        }
        return figure + " · " + b.confidenceLabel() + " · give or take " + Fmt.kcal(b.plusMinus());
    }

    /** The equation's card: its heading, the four terms with what the days put in each, and its words. */
    static List<String> equation(BmrEquation equation) {
        List<String> lines = new ArrayList<>();
        lines.add("[equation] " + equation.heading() + (equation.known() ? ", kcal a day" : ""));
        if (equation.known()) {
            lines.add("  eaten " + term(equation.eaten()) + " − (" + equation.restingLabel() + " "
                    + term(equation.resting()) + " + active " + term(equation.active()) + ") = weight change "
                    + (equation.weightChange() == null
                            ? "?"
                            : signed(Fmt.kcal(equation.weightChange()), equation.weightChange())));
        }
        lines.add("  " + equation.caption());
        if (equation.weightLine() != null) {
            lines.add("  " + equation.weightLine());
        }
        return lines;
    }

    private static String squares(List<BmrDay> days) {
        StringBuilder out = new StringBuilder();
        for (BmrDay day : days) {
            out.append(
                    switch (day.kind()) {
                        case LOGGED -> '■';
                        case FILLED_LATER -> '◪';
                        case NOT_LOGGED -> '□';
                        case LEFT_OUT -> '·';
                        case OPEN -> '◌';
                    });
        }
        return out.toString();
    }

    private static int places(Step step) {
        if ("kg".equals(step.unit())) {
            return step.label().contains("swing") ? 3 : 2;
        }
        if ("%".equals(step.unit())) {
            // A whole number as one, as the phone and the web write it.
            return step.value() == Math.rint(step.value()) ? 0 : step.value() < 0.1 ? 3 : 1;
        }
        return step.unit() == null && step.value() != Math.rint(step.value()) ? 2 : 0;
    }

    /** A change with its sign, so a rise can't be read as an amount. */
    private static String signed(String text, double value) {
        return value > 0 && text.chars().anyMatch(c -> c >= '1' && c <= '9') ? "+" + text : text;
    }

    private static String term(Double value) {
        return value == null ? "?" : Fmt.kcal(value);
    }
}
