package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Segment;
import app.relentless.engine.DayInput;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Prior;
import app.relentless.stats.ExplainApi.BmrEquation;
import app.relentless.stats.ExplainApi.BmrScaleRole;
import app.relentless.stats.ExplainApi.BmrScaleRow;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Terms;
import app.relentless.stats.RestingBurnFacts.Told;
import app.relentless.stats.RestingBurnWhy.Rests;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * What the resting burn sheet's pictures say (FR-TRD-06): the equation with the person's numbers in
 * it, the rows that set the figure beside what moved it, and the lines under each.
 */
final class RestingBurnPictures {

    /** A step this big isn't one to explain as small. */
    private static final double BIG_STEP = 0.25;

    /** The line over the last weeks has moved, to the eye, when its ends are this many kcal apart. */
    private static final double LINE_MOVED = 25;

    static final String RESTING_ISNT_MEASURED = "Resting isn't measured: it's the number that makes the rest add up.";

    private RestingBurnPictures() {}

    /**
     * The equation with what the days put in each place. With a sum, all four; the caption then says
     * how the days' own answer sits with the day's resting burn and which of the two the app goes by,
     * so they're never taken for each other. Without one, whatever is known is still shown, and
     * what's missing is named.
     */
    static BmrEquation equation(Snapshot snapshot, BmrPoint b, EngineParams p, Terms terms, Days days) {
        if (b.observed() != null) {
            String these = RestingBurnWords.these(b);
            boolean belowZero = RestingBurnSum.belowZero(terms);
            // A sum that can't be taken at its word, one behind a flagged figure and one below zero
            // have no give or take.
            boolean giveOrTake = !b.held() && RestingBurnWords.flag(b) == null && !belowZero;
            String alone = " On " + these + " alone that's " + Fmt.kcal(terms.resting())
                    + (belowZero ? ", " + RestingBurnWords.CANT_BE_RIGHT : "")
                    + (giveOrTake ? ", give or take " + RestingBurnWords.give(b.observedSd()) : "") + ".";
            String yours = " The app goes by your resting burn, " + Fmt.kcal(b.estimate()) + ", which ";
            Rests rests = Rests.of(snapshot, b);
            String sits;
            if (b.estimate() == null) {
                sits = belowZero ? "" : " That's too rough yet to be your resting burn.";
            } else if (Fmt.kcal(terms.resting()).equals(Fmt.kcal(b.estimate()))) {
                sits = " Your resting burn is the same.";
            } else if (RestingBurnWords.flag(b) != null) {
                sits = yours + "moves towards that a step a day.";
            } else if (rests.kind() == Rests.Kind.EARLIER) {
                sits = yours + "counts your days " + rests.earlier() + " too.";
            } else if (b.prior() != null) {
                sits = yours + "counts " + RestingBurnWords.startingFigure(b) + " too.";
            } else {
                sits = yours + "moves towards that a step a day.";
            }
            return new BmrEquation(
                    "An average day, " + stretches(b.segments()),
                    terms.eaten(),
                    terms.resting(),
                    terms.active(),
                    terms.change(),
                    "resting, " + these + " alone",
                    true,
                    RESTING_ISNT_MEASURED + alone + sits,
                    weightLine(b, p, terms));
        }
        boolean line = b.weightChange() != null && b.periodDays() != null && b.periodDays() > 0;
        Double change = line ? terms.change() : null;
        Double eaten = null;
        Double active = null;
        String heading;
        if (line) {
            // The weight change is known and what was eaten isn't. Active burn is shown when most of
            // the days have it, whether or not anything else was logged on them.
            heading = "An average day, " + stretches(b.segments());
            active = meanActive(snapshot, p, b.periodFrom(), b.periodTo().minusDays(1), false);
        } else {
            // Days are logged and the weight change is what's missing.
            List<LocalDate> counted = snapshot.inputs().subMap(b.windowFrom(), true, b.date(), true).values().stream()
                    .filter(input -> input.evidenceWeight(p) > 0)
                    .map(DayInput::date)
                    .toList();
            heading = counted.size() == 1
                    ? "The day you logged, " + Fmt.dayLong(counted.getFirst())
                    : counted.isEmpty()
                            ? "An average day"
                            : "An average day, " + Fmt.range(counted.getFirst(), counted.getLast());
            eaten = meanEaten(snapshot, p, b.windowFrom(), b.date());
            active = eaten == null ? null : meanActive(snapshot, p, b.windowFrom(), b.date(), true);
        }
        if (eaten == null && active == null && change == null) {
            return nothingKnown();
        }
        List<String> missing = new ArrayList<>();
        if (eaten == null) {
            missing.add(days.filledLater() > 0 ? "what you ate, logged and not filled in later" : "what you ate");
        }
        if (change == null) {
            missing.add("your weight change");
        }
        // Someone told there's no need to fill in the days they missed isn't then asked for them.
        String needs = b.gap() == Gap.LOGGED_APART
                ? " Too few of these days are logged to say what you ate over them."
                : " Still needed: " + String.join(" and ", missing) + ".";
        return new BmrEquation(
                heading,
                eaten,
                null,
                active,
                change,
                "resting",
                true,
                RESTING_ISNT_MEASURED + needs,
                line ? weightLine(b, p, terms) : null);
    }

    /**
     * The equation's card for someone with nothing to put in it: what the number will be, and no
     * blanks. Said as what's to come, so it can't be read against a first estimate that's worked out
     * from a profile.
     */
    static BmrEquation nothingKnown() {
        return new BmrEquation(
                "How it will be worked out",
                null,
                null,
                null,
                null,
                "resting",
                false,
                "Resting burn isn't measured. Once you've weighed in a few times and logged what you eat, it's the"
                        + " number that makes this add up for an average day: " + RestingBurnWords.ACTUALS_FORMULA
                        + ".",
                null);
    }

    /** The mean eaten over the days in a range that count, in whole kcal; null with none. */
    private static Double meanEaten(Snapshot snapshot, EngineParams p, LocalDate from, LocalDate to) {
        double sum = 0;
        int days = 0;
        for (DayInput input : snapshot.inputs().subMap(from, true, to, true).values()) {
            if (input.evidenceWeight(p) > 0 && input.intake() != null) {
                sum += input.intake();
                days++;
            }
        }
        return days == 0 ? null : RestingBurnWords.whole(sum / days);
    }

    /**
     * The mean active burn over the days in a range, in whole kcal.
     *
     * @param counted over the days that count, a day with none recorded as 0, as a sum takes them;
     *     otherwise over every day that has one, and null unless at least half the days do
     */
    private static Double meanActive(Snapshot snapshot, EngineParams p, LocalDate from, LocalDate to, boolean counted) {
        if (to.isBefore(from)) {
            return null;
        }
        double sum = 0;
        int days = 0;
        for (DayInput input : snapshot.inputs().subMap(from, true, to, true).values()) {
            Double active = input.activeKcal(p);
            if (counted ? input.evidenceWeight(p) > 0 : active != null) {
                sum += active == null ? 0 : active;
                days++;
            }
        }
        long span = ChronoUnit.DAYS.between(from, to) + 1;
        return days == 0 || (!counted && days * 2 < span) ? null : RestingBurnWords.whole(sum / days);
    }

    /**
     * The days along the line's stretches by their own dates: one stretch, two joined, or the whole
     * span and how many. A stretch runs from one weigh-in to another, and the days in it are the
     * first one's and each up to the day before the last: 6 days between weigh-ins on the 24th and
     * the 30th are the 24th to the 29th.
     */
    private static String stretches(List<Segment> segments) {
        Segment first = segments.getFirst();
        Segment last = segments.getLast();
        LocalDate lastDay = last.to().minusDays(1);
        return switch (segments.size()) {
            case 1 -> Fmt.range(first.from(), lastDay);
            case 2 -> Fmt.range(first.from(), first.to().minusDays(1)) + " and " + Fmt.range(last.from(), lastDay);
            default -> Fmt.range(first.from(), lastDay) + ", in " + segments.size() + " stretches";
        };
    }

    /** The weight change in kilos, and how it becomes kcal a day; null with no change to give. */
    static String weightLine(BmrPoint b, EngineParams p, Terms terms) {
        if (b.weightChange() == null || b.periodDays() == null || b.periodDays() == 0 || terms.change() == null) {
            return null;
        }
        double kg = Explainer.r2(b.weightChange());
        // With more than one stretch the kilos are theirs added up, which no two dots on the picture
        // of the weigh-ins show.
        int stretches = b.segments().size();
        String over = " over " + Fmt.count(b.periodDays(), "day")
                + (stretches < 2 ? "" : ", the " + (stretches == 2 ? "two" : stretches) + " stretches together,");
        if (kg == 0) {
            return "Your weight held level" + over + (stretches < 2 ? "," : "") + " so the weight change is 0.";
        }
        return "A " + BodyUnit.word() + " of body weight is about " + Fmt.number(BodyUnit.per(p.bmrKcalPerKg()), 0)
                + " kcal, so "
                + BodyUnit.weight(Math.abs(kg), 2) + " " + (kg > 0 ? "gained" : "lost") + over + " is "
                + Fmt.kcal(terms.change()) + " kcal a day.";
    }

    /** What the weigh-ins picture says under it: where the weight change is read from. */
    static String weighInsNote(BmrPoint b, boolean actuals) {
        if (!actuals) {
            return "This method reads the weight change from your weight trend, not from the weigh-ins themselves.";
        }
        return switch (b.segments().size()) {
            case 0 -> null;
            case 1 ->
                "The weight change is read along the straight line through your weigh-ins, not from your weight"
                        + " trend.";
            default ->
                "The weight change is read along the straight lines through your weigh-ins, one for each stretch, not"
                        + " from your weight trend.";
        };
    }

    /**
     * The rows of the picture that sets the day's resting burn beside what moved it: the figure the
     * day before, what the days say on their own, and the day's. A day it didn't move has no row for
     * the day before, which would only say the same again. A flagged figure, a sum that can't be
     * taken at its word and one below zero carry no give or take. With no figure, an answer below zero
     * has no picture at all: one impossible number on a scale of its own says nothing about how sure
     * anything is, and the why and the equation have said what it is.
     */
    static List<BmrScaleRow> scale(BmrPoint b, Terms terms, Told told, boolean actuals) {
        List<BmrScaleRow> rows = new ArrayList<>();
        if (b.estimate() == null && RestingBurnSum.belowZero(terms)) {
            return rows;
        }
        boolean flagged = RestingBurnWords.flag(b) != null;
        boolean sum = b.observed() != null && terms.resting() != null;
        boolean moved = b.previous() != null
                && b.estimate() != null
                && !(actuals && Fmt.kcal(b.previous()).equals(Fmt.kcal(b.estimate())));
        if (sum && moved) {
            rows.add(new BmrScaleRow(
                    BmrScaleRole.BEFORE,
                    RestingBurnWords.capitalised(told.before()),
                    RestingBurnWords.r(b.previous()),
                    actuals && !flagged ? RestingBurnWords.plusMinus(RestingBurnSum.previousSd(b)) : null));
        }
        if (sum) {
            rows.add(new BmrScaleRow(
                    BmrScaleRole.DAYS,
                    actuals
                            ? RestingBurnWords.capitalised(RestingBurnWords.these(b)) + " on their own"
                            : "These days on their own",
                    terms.resting(),
                    actuals && !b.held() && !flagged && !RestingBurnSum.belowZero(terms)
                            ? RestingBurnWords.plusMinus(b.observedSd())
                            : null));
            if (!actuals && b.held() && terms.used() != null) {
                rows.add(new BmrScaleRow(BmrScaleRole.HELD, "Held to the range expected", terms.used(), null));
            }
            if (!actuals && b.raw() != null && b.prior() != null && b.lambda() < 1) {
                rows.add(new BmrScaleRow(
                        BmrScaleRole.MIXED, "Mixed with your starting figure", RestingBurnWords.r(b.raw()), null));
            }
        }
        if (b.estimate() != null) {
            rows.add(new BmrScaleRow(
                    BmrScaleRole.FIGURE,
                    sum && moved ? RestingBurnWords.capitalised(told.day()) : "Your resting burn",
                    RestingBurnWords.r(b.estimate()),
                    flagged ? null : RestingBurnWords.plusMinus(b.estimateSd())));
        }
        return rows;
    }

    /**
     * How far the day's sum moved the figure, in a line under the picture; null when nothing could.
     * A small step is given its reason, the one the why gave: a step has one reason on the sheet.
     */
    static String movedNote(BmrPoint b, EngineParams p, Terms terms, Told told, boolean actuals) {
        if (b.observed() == null || b.previous() == null || b.estimate() == null) {
            return null;
        }
        String from = told.isToday() ? "yesterday's figure" : "the figure the day before";
        if (!actuals) {
            // This method may hold what the days say to the range expected, or mix it with the starting
            // figure, before the figure moves towards it; the picture has a row for each.
            boolean adjusted =
                    (b.held() && terms.used() != null) || (b.raw() != null && b.prior() != null && b.lambda() < 1);
            return RestingBurnWords.capitalised(told.day()) + " it moved " + Fmt.percent(p.bmrSmoothingBeta())
                    + " of the way from " + from + (adjusted ? " to the row above it." : " to what these days say.");
        }
        // Why days that are far out still count a little, so a step taken on them isn't a puzzle.
        String oddWeek = " One odd stretch of days can't drag your resting burn away, but something that lasts still"
                + " moves it, slowly.";
        boolean belowZero = RestingBurnSum.belowZero(terms);
        if (b.held()) {
            boolean stays = Fmt.kcal(b.previous()).equals(Fmt.kcal(b.estimate()));
            return (stays ? "It didn't move" : "It hardly moved") + ": what these days say "
                    + (belowZero ? "can't be right." : "is too far from it to take at its word.") + oddWeek;
        }
        if (b.freshDays() == 0) {
            return "It didn't move " + told.day() + ": these days have all been counted already.";
        }
        String moved = RestingBurnWords.capitalised(told.day()) + " it moved " + RestingBurnWords.share(b.lambda())
                + " of the way from " + from + " to what these days say.";
        Double before = RestingBurnSum.previousSd(b);
        if (b.lambda() >= BIG_STEP || before == null) {
            return moved;
        }
        // Why the step is small, by what makes it so: the days being a long way off, or rough, and
        // then for which reason, or simply that most of them were counted before.
        String because = " The step is small because ";
        int already = b.periodDays() - b.freshDays();
        String countedBefore = already + " of "
                + (b.periodDays() == 1 ? "this day" : "these " + b.periodDays() + " days")
                + (already == 1 ? " has" : " have") + " been counted already.";
        if (RestingBurnSum.far(b)) {
            return moved + because + "what they say "
                    + (belowZero ? "can't be right." : "is a long way from your resting burn.") + oddWeek;
        }
        boolean rough =
                RestingBurnSum.loose(b) || (b.periodDays() < RestingBurnSum.SHORT_SPAN_DAYS && b.observedSd() > before);
        if (!rough) {
            return already > 0 ? moved + because + countedBefore : moved;
        }
        if (RestingBurnSum.fastLeads(b)) {
            return moved + because + "a weight change this fast is partly water.";
        }
        if (RestingBurnSum.daysLead(b) && b.daysUsed() < b.periodDays()) {
            return moved + because + (b.periodDays() - b.daysUsed()) + " of these " + b.periodDays()
                    + " days aren't logged.";
        }
        return moved + " A weight change over " + Fmt.count(b.periodDays(), "day")
                + " is still rough, since one weigh-in"
                + " can sit " + BodyUnit.weight(b.weighInSwing(), 1) + " off on water alone"
                + (already > 0 ? ", and " + countedBefore : ".");
    }

    /** What "give or take" means for this figure, and what it can't allow for; null when none is shown. */
    static String giveOrTakeNote(BmrPoint b, Terms terms) {
        Double around = RestingBurnWords.plusMinus(b.estimateSd());
        if (b.estimate() == null || around == null || RestingBurnWords.flag(b) != null) {
            return null;
        }
        double figure = RestingBurnWords.whole(RestingBurnWords.r(b.estimate()));
        // One form whatever the figure rests on, so "give or take" always means the same thing.
        String range = "Give or take " + Fmt.kcal(around) + ": your true resting burn is probably between "
                + Fmt.kcal(figure - around) + " and " + Fmt.kcal(figure + around) + ", about two chances in three.";
        // Where the days put it outside that range and the figure is following them, the two would
        // seem to disagree unless it's said which way it's heading.
        String heading = "";
        Double days = terms.resting();
        if (RestingBurnSum.moving(b) && days != null && Math.abs(days - figure) > around) {
            boolean up = days > figure;
            heading = " On their own, " + RestingBurnWords.these(b) + " put it " + (up ? "above" : "below")
                    + " that range, and it's moving " + (up ? "up" : "down") + " towards them.";
        }
        if (!b.established()) {
            return (b.prior() != null && b.prior().source() == Prior.Source.MIFFLIN_ST_JEOR
                            ? range + " That's how far the usual figure for someone's height, weight, age and sex"
                                    + " tends to be from their true resting burn."
                            : range + " That's how far out a starting figure is allowed to be until your own data"
                                    + " checks it.")
                    + heading;
        }
        return range + " That allows for your weight's day-to-day swings and for days not logged, not for food or"
                + " activity logged wrong." + heading;
    }

    /**
     * What goes under the picture of the last weeks when it shows the figure leaving what it started
     * from: that the line is the estimate settling as the person's own days come in. Without it a
     * line that climbs for two weeks reads as a body that changed in two weeks. Null when the picture
     * doesn't start there, nothing of the person's own has moved it, or the line has hardly moved:
     * a level line needs no explaining.
     *
     * <p>Where the day's own days are doubted (far from the figure, or below zero), it doesn't say
     * the figure moves towards what they say, which the lines above have just said can't be taken at
     * its word: only that it has moved with the person's days.
     *
     * @param first the figure on the first day the picture draws
     */
    static String historyNote(BmrPoint b, BmrPoint first, Terms terms) {
        if (b.estimate() == null
                || b.prior() == null
                || b.checked() == null
                || RestingBurnWords.flag(b) != null
                || first == null
                || first.established()
                || Math.abs(b.estimate() - first.estimate()) < LINE_MOVED) {
            return null;
        }
        boolean doubted = b.held() || RestingBurnSum.far(b) || RestingBurnSum.belowZero(terms);
        return "It began at " + RestingBurnWords.startingFigure(b)
                + (doubted ? " and has moved with your own days since." : " and moves towards what your own days say.")
                + " The line is the estimate settling, not your body changing.";
    }
}
