package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.DayResult;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.Prior;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Terms;
import app.relentless.stats.RestingBurnFacts.Told;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Why a resting burn figure is what it is, in the two lines under it (FR-TRD-06): where the days put
 * it on their own, then what that does to the figure. For a flagged figure, why it looks wrong; with
 * nothing to work it out from, what's missing and where the figure stands.
 */
final class RestingBurnWhy {

    static final String NOT_WEIGHED_IN =
            "You haven't weighed in yet, and resting burn is worked out from how your weight changes.";

    static final String NEEDS_WEIGHT = "Even a first estimate needs your weight, so there's no figure yet.";

    static final String NEEDS_PROFILE = "With no height, date of birth or sex in your profile either, there's"
            + " nothing to estimate one from yet.";

    private RestingBurnWhy() {}

    /**
     * What the figure rests on besides the days this sum reads.
     *
     * @param kind the starting figure; earlier days of the person's own; or only these days, which
     *     have made it theirs since it started
     * @param upTo for earlier days well before these ones, the day they ran to: the figure has stood
     *     since then; null otherwise
     * @param before the first of the days this sum reads, which the earlier days come before; null
     *     with no sum
     */
    record Rests(Kind kind, LocalDate upTo, LocalDate before) {

        enum Kind {
            STARTING,
            EARLIER,
            THESE
        }

        static Rests of(Snapshot snapshot, BmrPoint b) {
            if (!b.established()) {
                return new Rests(Kind.STARTING, null, b.periodFrom());
            }
            DayResult then = b.periodFrom() == null ? null : snapshot.timeline().on(b.periodFrom());
            BmrPoint before = then == null ? null : then.bmr();
            if (before == null || !before.established() || before.checked() == null) {
                return new Rests(b.periodFrom() == null ? Kind.EARLIER : Kind.THESE, null, b.periodFrom());
            }
            boolean gap = before.checked().isBefore(b.periodFrom().minusDays(EvidenceBmr.STAND_IN_DAYS));
            return new Rests(Kind.EARLIER, gap ? before.checked() : null, b.periodFrom());
        }

        /**
         * The earlier days by their dates, so they're days a person can place: the ones before these
         * days start, or with a long break since, the ones up to the day they ran to. After "your
         * weigh-ins and logged days" or "your days".
         */
        String earlier() {
            if (upTo != null) {
                return "up to " + Fmt.dayLong(upTo);
            }
            return before == null ? "before these" : "before " + Fmt.dayLong(before);
        }

        /**
         * What a sum too rough to move the figure leaves it resting on, after "to move".
         *
         * @param startingFigure the starting figure as the sheet names it ({@link RestingBurnWords#startingFigure})
         */
        String unmoved(boolean stays, String startingFigure) {
            String far = stays ? "" : " far";
            return switch (kind) {
                case STARTING -> "it" + far + " from " + startingFigure;
                case THESE -> "it" + far;
                case EARLIER -> "it" + far + " from where your weigh-ins and logged days " + earlier() + " put it";
            };
        }
    }

    /**
     * Why the figure is what it is, in two short lines: where the days put it on their own, then what
     * that does to the figure. The second line is the verdict a reader is owed when the two numbers
     * differ: which one the app goes by, and why it hasn't gone all the way to the other.
     */
    static List<String> actualsWhy(BmrPoint b, Terms terms, Days days, Told told, Rests rests) {
        if (RestingBurnWords.flag(b) != null) {
            return flaggedWhy(b);
        }
        if (b.observed() == null) {
            return List.of(noSumLine(b, days), standsLine(b, days));
        }
        // An answer below zero is said to be impossible in the sentence that gives it, so it never
        // stands as a finding. That one, and a sum that can't be taken at its word, have no give or
        // take worth saying.
        boolean belowZero = RestingBurnSum.belowZero(terms);
        String first = says(b, terms, days)
                + (belowZero
                        ? ", " + RestingBurnWords.CANT_BE_RIGHT + "."
                        : b.held() ? "." : ", give or take " + RestingBurnWords.give(b.observedSd()) + ".");
        if (b.estimate() == null) {
            return List.of(
                    first,
                    (belowZero ? "So there's no figure yet" : rough(b) + " to stand as your resting burn")
                            + ", and your profile has nothing to estimate one from.");
        }
        if (b.previous() == null) {
            return List.of(first, "There's no usual figure to set it against, so that's your resting burn for now.");
        }
        // As the two are shown, so it never reads "went from 1,812 to 1,812".
        boolean stays = Fmt.kcal(b.previous()).equals(Fmt.kcal(b.estimate()));
        String move = stays
                ? told.day() + " it stays at " + Fmt.kcal(b.estimate())
                : told.day() + " it went from " + Fmt.kcal(b.previous()) + " to " + Fmt.kcal(b.estimate());
        int notLogged = b.periodDays() - b.daysUsed();
        // The line above has already said a number below zero can't be right, which is reason enough.
        String light = (belowZero ? "And " : "That's well below your resting burn, and ") + notLogged + " of those "
                + b.periodDays() + " days aren't logged";
        // Days that can't be taken at their word are said to be so first, new or not: it's what the
        // number in the line above needs said of it.
        if (b.held() || RestingBurnSum.far(b)) {
            String counts = b.held() ? ", so it hardly counts: " : ", so it counts for less: ";
            if (b.observed() < b.previous() && notLogged * RestingBurnSum.UNLOGGED_SHARE >= b.periodDays()) {
                return List.of(first, light + counts + move + ".");
            }
            // One reason for one step: the line above gave it.
            if (belowZero) {
                return List.of(
                        first,
                        (b.held() ? "So those days hardly count: " : "So those days count for less: ") + move + ".");
            }
            return List.of(
                    first,
                    (b.held()
                                    ? "That's too far from your resting burn to take at its word"
                                    : "That's a long way from your resting burn")
                            + counts + move + ".");
        }
        if (RestingBurnSum.lightDays(b)) {
            return List.of(first, light + ": " + move + ".");
        }
        if (b.freshDays() == 0) {
            return List.of(
                    first,
                    "Those days have all been counted already, so your resting burn stays at " + Fmt.kcal(b.estimate())
                            + ".");
        }
        if (RestingBurnSum.loose(b)) {
            return List.of(
                    first,
                    rough(b) + " to move " + rests.unmoved(stays, RestingBurnWords.startingFigure(b)) + ": " + move
                            + ".");
        }
        if (RestingBurnSum.inLine(b)) {
            return List.of(first, "That agrees with your resting burn, within its give or take: " + move + ".");
        }
        // Which way it's heading, so the two numbers aren't left for the reader to line up.
        boolean rougher = b.estimateSd() != null && b.observedSd() > b.estimateSd();
        String towards = b.observed() > b.previous()
                ? " resting burn moves up towards it"
                : " resting burn moves down towards it";
        return List.of(
                first,
                (rougher ? "That's still rough, so your" : "Your") + towards + " a step a day, not all at once: " + move
                        + ".");
    }

    /**
     * Where the days put resting burn on their own, up to the number. They're counted, and named by
     * the weigh-ins at each end: 6 days lie between weigh-ins on the 24th and the 30th, so the count
     * and the dates can't seem to disagree. When some of the days between don't count, it's the ones
     * that do: the ones logged, or with every day logged and a step in the weigh-ins, the ones that
     * count.
     */
    private static String says(BmrPoint b, Terms terms, Days days) {
        int counted = b.daysUsed();
        String which = counted == 1 ? "The one day" : "The " + counted + " days";
        if (counted < days.squares().size()) {
            which += counted == days.loggedAtTheTime() ? " you logged" : " that " + (counted == 1 ? "counts" : "count");
        }
        return which + " between your weigh-ins on " + Fmt.between(b.periodFrom(), b.periodTo())
                + (counted == 1 ? " puts it at " : " put it at ") + Fmt.kcal(terms.resting())
                + (counted == 1 ? " on its own" : " on their own");
    }

    /**
     * How a sum too rough to count for much is put, with the reason where there's one to give: a
     * weight changing faster than fat alone goes, days that aren't logged, or the days being few.
     */
    private static String rough(BmrPoint b) {
        if (RestingBurnSum.fastLeads(b)) {
            return "With your weight changing this fast, that's too rough";
        }
        if (RestingBurnSum.daysLead(b) && b.daysUsed() < b.periodDays()) {
            return "With only " + b.daysUsed() + " of those " + b.periodDays() + " days logged, that's too rough";
        }
        return b.periodDays() < RestingBurnSum.SHORT_SPAN_DAYS
                ? "Over only " + Fmt.count(b.periodDays(), "day") + " that's too rough"
                : "That's too rough";
    }

    /**
     * Flagged, never corrected (§5.3): the figure is outside the range expected around the starting
     * figure. The two lines say that it is, and the usual reason. The range is given to the nearest
     * 10: it's a rule of thumb, not a measurement.
     */
    private static List<String> flaggedWhy(BmrPoint b) {
        boolean below = b.plausibility() == Plausibility.BELOW_BAND;
        boolean fromProfile = b.prior() != null && b.prior().source() == Prior.Source.MIFFLIN_ST_JEOR;
        return List.of(
                Fmt.kcal(b.estimate()) + " looks too " + (below ? "low" : "high") + ": "
                        + (fromProfile
                                ? "from your height, weight, age and sex"
                                : "going by the starting figure you set")
                        + ", about " + Fmt.kcal(RestingBurnWords.toTen(b.bandLow())) + " to "
                        + Fmt.kcal(RestingBurnWords.toTen(b.bandHigh()))
                        + " is expected.",
                below
                        ? "It's the number that makes your logged food match your weight, so food left out of the log"
                                + " shows up here."
                        : "It's the number that makes your logs match your weight, so activity that wasn't recorded,"
                                + " or food logged twice, shows up here.");
    }

    /**
     * What a flagged figure's sheet says under the next step: where the number is heading, and what
     * it does and doesn't spoil. The day's balance still comes out about right, and that's said, but
     * never as the last word: the number isn't the person's resting burn, and the sheet says so.
     */
    static List<String> flaggedNotes(BmrPoint b, Terms terms, Days days) {
        if (RestingBurnWords.flag(b) == null) {
            return List.of();
        }
        boolean below = b.plausibility() == Plausibility.BELOW_BAND;
        List<String> notes = new ArrayList<>();
        if (b.observed() != null) {
            // Further out, or on its way back in.
            boolean furtherOut = below == b.observed() < b.estimate();
            String heading = furtherOut
                    ? " your resting burn keeps moving " + (below ? "down" : "up") + ", a step a day, until "
                            + (below ? "the whole day is logged." : "that's put right.")
                    : " your resting burn is moving back " + (below ? "up" : "down") + ", a step a day.";
            // A number below zero is never given without saying it can't be right.
            String so = RestingBurnSum.belowZero(terms) ? ", " + RestingBurnWords.CANT_BE_RIGHT + ", and" : ", so";
            notes.add(says(b, terms, days) + so + heading);
        }
        notes.add((below
                        ? "Your daily balance still comes out about right: the food missing from your log is"
                                + " missing from this number too."
                        : "Your daily balance still comes out about right: activity missing from your active"
                                + " burn is in this number instead.")
                + " But it isn't your real resting burn.");
        return notes;
    }

    private static String noSumLine(BmrPoint b, Days days) {
        return switch (b.gap()) {
            case ONE_WEIGH_IN -> "One weigh-in so far, and it takes two to see your weight change.";
            case JUMP ->
                "Your weigh-ins are further apart than a body changes in the time between them, so there's no weight"
                        + " change to read yet.";
            case NO_COMPLETE_DAYS -> {
                String between = " between your weigh-ins on " + Fmt.between(b.periodFrom(), b.periodTo());
                if (days.filledLater() == 0) {
                    yield "You've weighed in from " + Fmt.range(b.periodFrom(), b.periodTo())
                            + ", but nothing you ate is logged on those days to set your weight change against.";
                }
                yield days.filledLater() == days.squares().size()
                        ? "The " + Fmt.count(days.squares().size(), "day") + between
                                + " were filled in later, which is an estimate, so there's nothing of your own to work"
                                + " it out from."
                        : "The days" + between + " are either not logged or filled in later, so there's nothing of"
                                + " your own to work it out from.";
            }
            case LOGGED_APART -> {
                double kg = Explainer.r2(b.weightChange());
                String weight = Math.abs(kg) < 0.05
                        ? "Your weight is where it was at"
                        : "Your weight is " + (kg > 0 ? "up " : "down ") + BodyUnit.weight(Math.abs(kg), 1) + " since";
                int logged = days.loggedAtTheTime();
                yield weight + " your weigh-in on " + Fmt.dayLong(b.periodFrom()) + ", but only " + logged
                        + " of those "
                        + days.squares().size() + " days " + (logged == 1 ? "is" : "are")
                        + " logged, too few to say what you ate over them.";
            }
            default ->
                days.weighedBefore()
                        ? "You haven't weighed in since " + Fmt.dayLong(days.lastWeighIn())
                                + ", so there's no weight change to work it out from."
                        : NOT_WEIGHED_IN;
        };
    }

    /** Where the figure stands with nothing to move it. */
    static String standsLine(BmrPoint b, Days days) {
        if (b.estimate() == null) {
            return days.profileComplete() && !days.weighedBefore() ? NEEDS_WEIGHT : NEEDS_PROFILE;
        }
        if (b.established()) {
            return "So it stays at " + Fmt.kcal(b.estimate()) + ", where your weigh-ins and logged days"
                    + (b.checked() == null ? "" : " up to " + Fmt.dayLong(b.checked())) + " left it.";
        }
        return "For now it's " + RestingBurnWords.startingFigure(b) + ".";
    }
}
