package app.relentless.stats;

import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.Explanation;
import java.util.ArrayList;
import java.util.List;

/**
 * The resting burn sheet as the phone and the web lay it out, in plain text: what a person reads
 * from top to bottom before opening the full working. Tests read the copy through this, so they
 * read what a person does.
 */
final class RestingBurnSheet {

    private RestingBurnSheet() {}

    /** The lines above the fold: the figure, why, anything about the weigh-ins, what to do, the equation. */
    static List<String> lines(Explanation e) {
        List<String> lines = new ArrayList<>();
        BmrWorking b = e.bmr();
        if (b == null) {
            lines.add("Resting burn: none yet");
            lines.add(e.summary());
            return lines;
        }
        lines.add(header(e, b));
        lines.addAll(b.why());
        b.weighInNotes().forEach(note -> lines.add("• " + note));
        lines.add("Next: " + b.next());
        lines.add(heading(b));
        lines.add(equation(b));
        lines.add(caption(b));
        return lines;
    }

    /** The whole sheet, the full working included. */
    static String text(Explanation e) {
        List<String> lines = new ArrayList<>(lines(e));
        BmrWorking b = e.bmr();
        if (b != null) {
            lines.add("");
            lines.add("See the full working:");
            // In the order the sheet gives them: with the picture of the days, with the figure's margin,
            // then whatever else there is to say, and the sums.
            b.dayNotes().forEach(note -> lines.add("Days · " + note));
            if (b.marginNote() != null) {
                lines.add(b.marginNote());
            }
            e.notes().stream()
                    .filter(note ->
                            !b.weighInNotes().contains(note) && !b.dayNotes().contains(note))
                    .forEach(note -> lines.add("• " + note));
            lines.add(e.worked());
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

    /** The equation card's heading: the days its numbers are an average of. */
    static String heading(BmrWorking b) {
        if (b.periodFrom() == null) {
            return "An average day:";
        }
        return "An average day, " + Fmt.dayOfMonth(b.periodFrom()) + " to " + Fmt.dayOfMonth(b.periodTo()) + ":";
    }

    /** The one equation, with what these days put in each place. */
    static String equation(BmrWorking b) {
        return "Eaten " + term(b.meanIntake()) + " − (Resting " + term(b.observed()) + " + Active "
                + term(b.meanActive()) + ") = Weight change "
                + (b.impliedBalance() == null ? "?" : signed(Fmt.kcal(b.impliedBalance()), b.impliedBalance()));
    }

    static String caption(BmrWorking b) {
        if (b.periodFrom() == null) {
            return "Your own numbers go here once there's a weight change to measure.";
        }
        return "kcal a day · " + b.daysLogged() + " of " + b.periodDays() + " days logged · "
                + b.weighIns().size() + " weigh-ins · weight "
                + signed(Fmt.number(b.weightChange(), 2), b.weightChange()) + " kg";
    }

    /** A change with its sign, so a rise can't be read as an amount. */
    private static String signed(String text, double value) {
        return value > 0 && text.chars().anyMatch(c -> c >= '1' && c <= '9') ? "+" + text : text;
    }

    private static String term(Double value) {
        return value == null ? "?" : Fmt.kcal(value);
    }
}
