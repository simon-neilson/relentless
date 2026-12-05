package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.Prior;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The words and numbers every part of the resting burn sheet shares (FR-TRD-06), so one thing is
 * always said one way: the flag on a figure outside the range expected, a give or take to the nearest
 * 10, the starting figure by what it is.
 */
final class RestingBurnWords {

    /** A starting figure worked out from a profile, where the sheet hasn't named one yet: by what it is. */
    private static final String USUAL_FIGURE = "the usual figure for your height, weight, age and sex";

    static final String ACTUALS_FORMULA = "eaten − (resting + active) = weight change";

    /**
     * Said straight after a days' own answer that comes out below zero ({@link
     * RestingBurnSum#belowZero}), in the same sentence, so an impossible number never stands as a
     * finding.
     */
    static final String CANT_BE_RIGHT = "which can't be right: a resting burn is never below zero";

    private RestingBurnWords() {}

    /** To the nearest whole number, a half away from zero, as the phone and the web round. */
    static Double whole(Double value) {
        return value == null
                ? null
                : Double.valueOf(BigDecimal.valueOf(value)
                        .setScale(0, RoundingMode.HALF_UP)
                        .doubleValue());
    }

    /**
     * The starting figure where the sheet hasn't named one yet: one worked out from the profile by
     * what it is, and one set by hand as that.
     */
    static String startingFigure(BmrPoint b) {
        return b.prior() != null && b.prior().source() == Prior.Source.MIFFLIN_ST_JEOR
                ? USUAL_FIGURE
                : "the starting figure you set";
    }

    /** The flag the sheet shows in place of the confidence, or null with none. */
    static String flag(BmrPoint b) {
        return switch (b.plausibility()) {
            case BELOW_BAND -> "Looks too low";
            case ABOVE_BAND -> "Looks too high";
            default -> null;
        };
    }

    static double toTen(double kcal) {
        return Math.round(kcal / 10) * 10.0;
    }

    /** The days a sum is read over, as its sentences name them: these 6 days. */
    static String these(BmrPoint b) {
        return b.periodDays() == 1 ? "this day" : "these " + b.periodDays() + " days";
    }

    /**
     * A give or take as the sheet shows it: to the nearest 10 kcal, and never less than 10. Rounded
     * from the whole number the working prints, so the two never seem to disagree.
     */
    static Double plusMinus(Double sd) {
        return sd == null ? null : Double.valueOf(Math.max(10, Math.round(Math.round(sd) / 10.0) * 10));
    }

    /**
     * How far the figure moved, as a percentage to a tenth, and finer when it's tiny. A whole number
     * is written as one, as the table under the working writes it: 3%, not 3.0%.
     */
    static String share(double share) {
        String text = Fmt.number(share * 100, share > 0 && share < 0.001 ? 3 : 1);
        return (text.endsWith(".0") ? text.substring(0, text.length() - 2) : text) + "%";
    }

    static String give(Double sd) {
        return Fmt.kcal(plusMinus(sd));
    }

    static String gapText(Gap gap, boolean actuals) {
        return switch (gap) {
            case NONE -> "";
            case NO_COMPLETE_DAYS ->
                actuals
                        ? "nothing you ate is logged over the days your weigh-ins cover"
                        : "no days logged in the days it looks back over";
            case NO_WEIGH_INS -> "no weigh-ins in the days it looks back over, so the weight change can't be seen";
            case NO_TREND_SPAN -> "weigh-ins only started today, so there's no change to measure yet";
            case ONE_WEIGH_IN -> "one weigh-in so far, and it takes two to see a change";
            case JUMP -> "your weigh-ins are further apart than a body changes in the time between them";
            case LOGGED_APART -> "too few of the days your weigh-ins cover are logged to say what you ate over them";
        };
    }

    static String capitalised(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static Double r(Double value) {
        return StatsService.round(value);
    }
}
