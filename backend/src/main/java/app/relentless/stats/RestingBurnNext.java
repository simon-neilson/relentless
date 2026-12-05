package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Confidence;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.DayInput;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr.Place;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.RestingBurnChecks.FastSaid;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Told;
import app.relentless.stats.RestingBurnNotes.WeighInNotes;
import app.relentless.stats.StatsApi.BmrConfidence;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * The one thing to do about a resting burn figure (FR-TRD-06): what would fix or tighten it most,
 * said so it can be done, or that there's nothing to do. Never a list, and never a setting when the
 * cause is the data.
 */
final class RestingBurnNext {

    /**
     * How far back resting burn looks unless a person changes it: the default of {@code
     * bmr.windowDays}, which a test holds this to. The sheet names it when a shorter one is what's
     * holding the figure back.
     */
    static final int USUAL_LOOK_BACK = 28;

    /**
     * How long weighing in and logging every day takes to make a starting figure an early read, and
     * to make it firm, as the sheet tells people to expect. Measured on simulated people ({@code
     * EvidenceBmrSimulatedPeopleTest.howLongItTakesToBecomeAPersonsOwn}): days 7 to 10, and 23 to 33.
     */
    private static final String EARLY_AFTER = "about a week";

    private static final String FIRM_AFTER = "about four weeks";

    /** Under this many days to go on, "about a week" is still ahead, and the sheet says how many there are. */
    private static final int EARLY_DAYS = 7;

    /** Within this many days of it, "about a week" is nearly here, and the sheet says "a few more". */
    private static final int NEARLY_DAYS = 2;

    private static final String ADD_PROFILE = "Add your height, date of birth and sex to your profile";

    /** What to do when what's logged as eaten is too little for what the weight did. */
    private static final String LOG_THE_WHOLE_DAY =
            "Log the whole day from here on, snacks and drinks too. If you already do, check for activity counted"
                    + " twice.";

    /**
     * With this many weigh-ins unused for want of logged days around them, and one in {@link
     * RestingBurnSum#UNLOGGED_SHARE} or more of those read, logging on the days of a weigh-in is the thing to do.
     */
    private static final int UNUSED_WEIGH_INS = 3;

    private RestingBurnNext() {}

    /**
     * The one thing to do next: what would fix or tighten the figure most, or that there's nothing to
     * do. A weigh-in that's wrong comes first, then a figure that's flagged, then days that say
     * something far from it, then whatever it's short of. Each says what to do, and where it's worth
     * knowing, what happens if nothing is done.
     */
    static String actualsNext(
            Snapshot snapshot,
            BmrPoint b,
            EngineParams p,
            Days days,
            Optional<Suspect> suspect,
            WeighInNotes about,
            Told told) {
        if (!days.slips().isEmpty()) {
            BmrWeighIn slip = days.slips().getFirst();
            return "Correct or delete the weigh-in of " + BodyUnit.weighIn(slip.kg()) + " on "
                    + Fmt.dayLong(slip.date()) + ".";
        }
        if (!days.strays().isEmpty()) {
            BmrWeighIn stray = days.strays().getFirst().weighIn();
            return "Check the weigh-in of " + BodyUnit.weighIn(stray.kg()) + " on " + Fmt.dayLong(stray.date())
                    + ", and correct or delete it if it's wrong.";
        }
        if (about.waiting() != null) {
            boolean onTheDay = told.isToday() && about.waiting().date().equals(b.date());
            return "Weigh in again" + (onTheDay ? " tomorrow" : "") + ": one more weigh-in shows whether "
                    + BodyUnit.weighIn(about.waiting().kg())
                    + " is a new level, such as a different scale, or a one-off to correct or delete.";
        }
        if (about.step()) {
            return "If one of those weigh-ins is a wrong entry, correct or delete it. Otherwise there's nothing to do.";
        }
        if (suspect.isPresent()) {
            BmrWeighIn odd = suspect.get().weighIn();
            return "Check the weigh-in of " + BodyUnit.weighIn(odd.kg()) + " on " + Fmt.dayLong(odd.date()) + ": it's "
                    + BodyUnit.weight(Math.abs(suspect.get().off()), 1) + " "
                    + (suspect.get().off() > 0 ? "above" : "below") + " your other weigh-ins around then.";
        }
        if (b.plausibility() == Plausibility.BELOW_BAND) {
            return LOG_THE_WHOLE_DAY;
        }
        if (b.plausibility() == Plausibility.ABOVE_BAND) {
            return "Log any exercise that isn't being recorded, and check for food logged twice.";
        }
        if (b.observed() == null) {
            return noSumNext(snapshot, b, p, days);
        }
        if (b.estimate() == null) {
            // Days that come to less than nothing aren't a figure in the making, however many more of
            // them there are. Unless the weight rose too fast to be fat, which passes, what's logged as
            // eaten doesn't cover the rest, and the log is what's short.
            if (b.previous() == null
                    && b.observed() <= 0
                    && RestingBurnChecks.fastSaid(b).isEmpty()) {
                return days.profileComplete()
                        ? LOG_THE_WHOLE_DAY
                        : ADD_PROFILE + " for a first estimate now. For one from your own days, log the whole day,"
                                + " snacks and drinks too.";
            }
            return (days.profileComplete() ? "Keep" : ADD_PROFILE + " for a first estimate now, or keep")
                    + " weighing in and logging: about a week and a half of both gives a first figure.";
        }
        if (b.previous() != null && (b.held() || RestingBurnSum.far(b))) {
            return farOutNext(b);
        }
        if (RestingBurnSum.lightDays(b)) {
            return "Log some of the days you'd usually skip too. The days you logged are light for what your weight"
                    + " did, and if only lighter days are logged, your resting burn drifts low.";
        }
        if (RestingBurnSum.daysLead(b) && b.daysUsed() < b.periodDays()) {
            return days.filledLater() > 0
                    ? "Log what you eat as you go, on more of your days: days filled in later are estimates, so they"
                            + " can't count."
                    : "Log what you eat on more of your days from here on: even every second day tightens it.";
        }
        FastChange fast = b.fastChange();
        if (RestingBurnSum.fastLeads(b) && fast != null && fast.days() > 0) {
            // Nothing to slow down or put right: it's said as what the figure does, not as advice.
            return "Nothing to change: keep weighing in and logging. A change this fast is partly water, which your"
                    + " resting burn already allows for. Once it slows, your days count in full.";
        }
        if (shortLookBack(snapshot, b, p)) {
            return "Set resting burn to look back " + USUAL_LOOK_BACK + " days, the usual, in Calculations: over "
                    + b.windowDays() + " days your weigh-ins can't pin a weight change, so it learns slowly.";
        }
        long unused = days.used().stream()
                .filter(reading -> days.place(reading) == Place.NOT_LOGGED
                        && reading.date().isBefore(b.periodTo()))
                .count();
        if (unused >= UNUSED_WEIGH_INS
                && unused * RestingBurnSum.UNLOGGED_SHARE >= days.used().size()) {
            return "Log what you eat on more of your days: a weigh-in only counts when the days around it are logged,"
                    + " and " + unused + " of your last " + days.used().size() + " weigh-ins couldn't be used.";
        }
        return BmrConfidence.of(b) == BmrConfidence.FIRM
                ? "Nothing you need to do: it keeps itself up to date as you weigh in and log."
                : keepGoing(b);
    }

    /**
     * For a figure on its way to being the person's own: keep going, and how long it takes. It says
     * how many days there are so far, so "about a week" isn't read as a week from now, and with a
     * week nearly up it says a few more. The next label up is named with the one it has now, so "an
     * early read" isn't met for the first time here. How long firm takes is said only when it looks
     * back the usual number of days or more: a shorter look-back never has weigh-ins far enough apart
     * for that, and says so itself once it's what holds the figure back ({@link #shortLookBack}).
     */
    private static String keepGoing(BmrPoint b) {
        String keep = "Keep weighing in and logging what you eat";
        String soFar = "You have " + Fmt.count(b.periodDays(), "day") + " so far";
        boolean usual = b.windowDays() >= USUAL_LOOK_BACK;
        // A figure nothing has checked lately has "Last checked" for its label, not "Rough estimate".
        boolean lately = b.checked() == null || !b.checked().isBefore(b.windowFrom());
        if (BmrConfidence.of(b) == BmrConfidence.STARTING && lately) {
            String rung = "from a rough estimate to an early read";
            if (b.periodDays() >= EARLY_DAYS) {
                return keep + ". About a week of both takes it " + rung
                        + (usual ? ", and " + FIRM_AFTER + " makes it firm." : ".");
            }
            return b.periodDays() < EARLY_DAYS - NEARLY_DAYS
                    ? keep + ". " + soFar + ": at " + EARLY_AFTER + " it goes " + rung
                            + (usual ? ", and at " + FIRM_AFTER + " it's firm." : ".")
                    : keep + ". " + soFar + ": a few more should take it " + rung
                            + (usual ? ", and " + FIRM_AFTER + " makes it firm." : ".");
        }
        // Still short of the days it looks back over, so there's more to come just by carrying on.
        return usual && b.periodDays() < b.windowDays() - 1
                ? keep + ". " + soFar + ", and at " + FIRM_AFTER + " it's firm."
                : keep + ": each week of both makes it surer.";
    }

    /**
     * What to do about days that say something far from the figure. A weight change too fast to be all
     * fat points at the weigh-ins, and water passes. Otherwise it's the logging first: what's logged
     * is too little (or too much) for what the weight did, and with many of the days not logged, the
     * days logged can't have been like the rest.
     */
    private static String farOutNext(BmrPoint b) {
        String dates = "from " + Fmt.range(b.periodFrom(), b.periodTo());
        Optional<FastSaid> fast = RestingBurnChecks.fastSaid(b);
        if (fast.isPresent()) {
            // Water is named here, since the note that explains it comes after this on the sheet.
            return "Check that your weigh-ins " + dates + " are right and from one scale. If they are, carry on as you"
                    + " are: a " + (fast.get().rising() ? "rise" : "fall")
                    + " this fast is partly water, which passes.";
        }
        boolean below = b.observed() < b.previous();
        int notLogged = b.periodDays() - b.daysUsed();
        if (below && notLogged * RestingBurnSum.UNLOGGED_SHARE >= b.periodDays()) {
            return "The days you logged are too light for what your weight did. Log more of your days from here on,"
                    + " the bigger ones too.";
        }
        return "Check for " + (below ? "meals" : "activity") + " not logged, or a weigh-in that's off, " + dates
                + ". If it's all right, there's nothing to do: a real change brings your resting burn with it.";
    }

    /**
     * Whether a look-back shorter than the usual is what's holding the figure back: the weigh-ins fill
     * the days it looks back over, there's more logged before them that a longer one would take in,
     * and the figure still isn't firm.
     */
    private static boolean shortLookBack(Snapshot snapshot, BmrPoint b, EngineParams p) {
        if (b.windowDays() >= USUAL_LOOK_BACK || b.confidence() == Confidence.FIRM) {
            return false;
        }
        boolean full = !b.periodFrom().isAfter(b.windowFrom().plusDays(2));
        DayInput before = snapshot.inputs().get(b.windowFrom().minusDays(1));
        return full && before != null && before.evidenceWeight(p) > 0;
    }

    /** What to do when there's nothing to work the figure out from. */
    private static String noSumNext(Snapshot snapshot, BmrPoint b, EngineParams p, Days days) {
        boolean noFigure = b.estimate() == null;
        return switch (b.gap()) {
            case ONE_WEIGH_IN, JUMP ->
                noFigure && !days.profileComplete()
                        ? ADD_PROFILE + " for a first estimate, and keep weighing in and logging what you eat."
                        : "Weigh in again over the next few days and log what you eat. After " + EARLY_AFTER
                                + " of both, it starts to become your own.";
            case NO_COMPLETE_DAYS -> {
                if (days.filledLater() > 0) {
                    yield "Log what you eat as you go, from here on: days filled in later are estimates, so they"
                            + " can't count.";
                }
                if (noFigure) {
                    yield "Log what you eat on the days you weigh in.";
                }
                yield b.established()
                        ? "Nothing you need to do. Logging what you eat again would bring it up to date."
                        : "Nothing you need to do: this is a fair estimate to go on. To make it your own, log what you"
                                + " eat for a week or two while you keep weighing in.";
            }
            case LOGGED_APART ->
                "Keep weighing in, and log what you eat from here on: " + EARLY_AFTER
                        + " of both brings it up to date. There's no need to fill in the days you missed.";
            default -> {
                if (days.weighedBefore()) {
                    boolean loggedSince =
                            snapshot.inputs().subMap(days.lastWeighIn(), true, b.date(), true).values().stream()
                                    .anyMatch(input -> input.evidenceWeight(p) > 0);
                    yield loggedSince
                            ? "Weigh in: one weigh-in brings it up to date with the days you've logged since."
                            : "Weigh in, and log what you eat from here on.";
                }
                if (noFigure) {
                    yield firstStepsNext(days.profileComplete());
                }
                yield "To check it against your own data, weigh in over a week or so and log what you eat.";
            }
        };
    }

    /** The first thing to do for someone with no figure and no weigh-in. */
    static String firstStepsNext(boolean profileComplete) {
        return profileComplete
                ? "Weigh in. One weigh-in gives a first estimate, and " + EARLY_AFTER
                        + " of weigh-ins and logged food starts to make it your own."
                : ADD_PROFILE + ", and weigh in: together they give a first estimate.";
    }

    /**
     * A weigh-in to check: the one that sits furthest from the line through the others, when it's
     * further than their swing can explain and stands clear of the rest. One this far out tilts the
     * line, and the weight change with it.
     *
     * @param off how far it sits from that line, kg: positive above
     */
    record Suspect(BmrWeighIn weighIn, double off) {

        /** Fewer than this and each one is as far from the others' line as the next, so none stands out. */
        private static final int READINGS = 4;

        /**
         * How many of a weigh-in's usual swings from the others' line it takes, when what the days say
         * is far from the figure: something is off, and this is the likeliest thing.
         */
        private static final double SWINGS_WHEN_FAR_OUT = 3;

        /** How many it takes with nothing else amiss. A day's water can be worth two or three. */
        private static final double SWINGS = 5;

        /** It has to be this many times further out than the next furthest. */
        private static final double CLEAR_OF_NEXT = 1.5;

        static Optional<Suspect> among(List<BmrWeighIn> used, Double swing, boolean farOut) {
            if (swing == null || swing <= 0 || used.size() < READINGS) {
                return Optional.empty();
            }
            Suspect worst = null;
            double worstScore = 0;
            double nextScore = 0;
            for (BmrWeighIn one : used) {
                double count = used.size() - 1.0;
                double meanT = 0;
                double meanW = 0;
                for (BmrWeighIn other : used) {
                    if (other != one) {
                        meanT += day(used, other);
                        meanW += other.kg();
                    }
                }
                meanT /= count;
                meanW /= count;
                double spreadT = 0;
                double together = 0;
                for (BmrWeighIn other : used) {
                    if (other != one) {
                        double t = day(used, other) - meanT;
                        spreadT += t * t;
                        together += t * (other.kg() - meanW);
                    }
                }
                double t = day(used, one) - meanT;
                double off = one.kg() - (meanW + together / spreadT * t);
                // How far a weigh-in usually sits from a line drawn through the others.
                double usual = swing * Math.sqrt(1 + 1 / count + t * t / spreadT);
                double score = Math.abs(off) / usual;
                if (score > worstScore) {
                    nextScore = worstScore;
                    worstScore = score;
                    worst = new Suspect(one, off);
                } else if (score > nextScore) {
                    nextScore = score;
                }
            }
            double swings = farOut ? SWINGS_WHEN_FAR_OUT : SWINGS;
            return worstScore > swings && worstScore >= CLEAR_OF_NEXT * nextScore
                    ? Optional.of(worst)
                    : Optional.empty();
        }

        private static long day(List<BmrWeighIn> used, BmrWeighIn one) {
            return ChronoUnit.DAYS.between(used.getFirst().date(), one.date());
        }
    }
}
