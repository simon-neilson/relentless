package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Segment;
import app.relentless.engine.BmrPoint.TrendCheck;
import app.relentless.engine.DayInput;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.EvidenceBmr.Place;
import app.relentless.engine.Reading;
import app.relentless.stats.ExplainApi.BmrDayKind;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.StrayWeighIn;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * What else the resting burn sheet has to say (FR-TRD-06): weigh-ins the weight change isn't read
 * from and why, a change too fast to be all fat, a weight trend that disagrees with the weigh-ins,
 * and what goes with the picture of the days.
 */
final class RestingBurnNotes {

    /**
     * The weight trend is said to sit away from the weigh-ins when it's to one side of every one, by
     * this many of a weigh-in's usual swings or more on average (about 1% of body weight).
     */
    private static final double TREND_OFF_SWINGS = 2;

    private RestingBurnNotes() {}

    /**
     * What there is to say about weigh-ins the weight change isn't read from, and what follows for
     * the one thing to do.
     *
     * @param first notes on weigh-ins left out as wrong, set apart by a jump, or outside the days
     *     that were logged: they change what's read
     * @param last notes on weigh-ins waiting for the days after them to be logged
     * @param waiting the latest weigh-in, when a jump sets it aside until the next one; null otherwise
     * @param step whether the change is read on each side of a step between two runs of weigh-ins
     */
    record WeighInNotes(List<String> first, List<String> last, BmrWeighIn waiting, boolean step) {

        static WeighInNotes of(BmrPoint b, EngineParams p, Days days) {
            List<String> first = new ArrayList<>();
            List<String> last = new ArrayList<>();
            for (BmrWeighIn slip : days.slips()) {
                first.add("The weigh-in of " + BodyUnit.weighIn(slip.kg()) + " on " + Fmt.dayLong(slip.date())
                        + " is left out: it's too far from your others to be a weight.");
            }
            for (StrayWeighIn stray : days.strays()) {
                first.add("The weigh-in of " + BodyUnit.weighIn(stray.weighIn().kg()) + " on "
                        + Fmt.dayLong(stray.weighIn().date()) + " is left out: it's "
                        + BodyUnit.weight(Math.abs(stray.off()), 1) + " " + (stray.off() > 0 ? "above" : "below")
                        + " the weigh-ins either side of it.");
            }
            List<Reading> used = days.used();
            BmrWeighIn waiting = null;
            boolean step = false;
            Set<LocalDate> said = new TreeSet<>();
            for (int i = 1; i < used.size(); i++) {
                Reading before = used.get(i - 1);
                Reading after = used.get(i);
                if (days.place(before) == Place.NOT_LOGGED
                        || days.place(after) == Place.NOT_LOGGED
                        || !EvidenceBmr.jump(before, after, p)) {
                    continue;
                }
                double by = after.value() - before.value();
                String size = BodyUnit.weight(Math.abs(by), 1) + " ";
                int apart = (int) ChronoUnit.DAYS.between(before.date(), after.date());
                String more = "more than body fat changes in " + (apart == 1 ? "a day" : apart + " days");
                boolean latest = i == used.size() - 1;
                if (days.place(after) == Place.APART && latest) {
                    waiting = Days.point(after);
                    first.add("Your weigh-in of " + BodyUnit.weighIn(after.value()) + " on " + Fmt.dayLong(after.date())
                            + " is " + size + (by > 0 ? "above" : "below") + " the one before it, " + more
                            + ". It's set aside until your next weigh-in shows whether it's a new level or a"
                            + " one-off.");
                } else if (days.place(after) == Place.APART) {
                    if (said.add(after.date())) {
                        first.add("Your weigh-in of " + BodyUnit.weighIn(after.value()) + " on "
                                + Fmt.dayLong(after.date()) + " is " + size + (by > 0 ? "above" : "below")
                                + " the one before it, " + more + ", so it's left off the line.");
                    }
                } else if (days.place(before) == Place.APART) {
                    if (said.add(before.date())) {
                        first.add("Your weigh-in of " + BodyUnit.weighIn(before.value()) + " on "
                                + Fmt.dayLong(before.date()) + " is " + size + (by > 0 ? "below" : "above")
                                + " the next one, " + more + ", so it's left off the line.");
                    }
                } else {
                    step = true;
                    first.add("Between " + Fmt.between(before.date(), after.date()) + " your weigh-ins step "
                            + (by > 0 ? "up " : "down ") + size.strip() + ", " + more
                            + ". That's more likely another scale, a wrong entry or water, so the change is read on"
                            + " each side of the step, not across it.");
                }
            }
            // Weigh-ins outside the days that were logged, in runs: before the line, between two of
            // its stretches, or after it.
            boolean line = !b.segments().isEmpty();
            for (int i = 0; line && i < used.size(); i++) {
                if (days.place(used.get(i)) != Place.NOT_LOGGED) {
                    continue;
                }
                int end = i;
                while (end + 1 < used.size() && days.place(used.get(end + 1)) == Place.NOT_LOGGED) {
                    end++;
                }
                List<Reading> run = used.subList(i, end + 1);
                LocalDate from = run.getFirst().date();
                LocalDate to = run.getLast().date();
                String which = named(run);
                boolean one = run.size() == 1;
                if (to.isBefore(b.periodFrom())) {
                    first.add(which + (one ? " isn't" : " aren't") + " used: the days after " + (one ? "it " : "them ")
                            + days.notCounted(to, b.periodFrom()) + ", so the weight change is read from "
                            + Fmt.dayLong(b.periodFrom()) + ".");
                } else if (from.isAfter(b.periodTo())) {
                    LocalDate lastLogged = days.lastLogged();
                    last.add(which + (one ? " isn't" : " aren't") + " used yet: "
                            + (lastLogged == null
                                    ? "the days before " + (one ? "it" : "them") + " aren't logged."
                                    : "nothing is logged after " + Fmt.dayLong(lastLogged) + "."));
                } else {
                    // The weigh-ins either side of the run are the ends of the line's stretches.
                    LocalDate before = used.get(i - 1).date();
                    LocalDate after = used.get(end + 1).date();
                    first.add(which + (one ? " isn't" : " aren't") + " used: "
                            + (one ? "the days around it " : "the days around them ")
                            + days.notCounted(before, after) + ".");
                }
                i = end;
            }
            return new WeighInNotes(first, last, waiting, step);
        }

        /** A run of weigh-ins as a sentence starts with them: one by its weight and day, more by their days. */
        private static String named(List<Reading> run) {
            Reading first = run.getFirst();
            Reading last = run.getLast();
            return switch (run.size()) {
                case 1 -> "Your weigh-in of " + BodyUnit.weighIn(first.value()) + " on " + Fmt.dayLong(first.date());
                case 2 -> "Your weigh-ins on " + Fmt.between(first.date(), last.date());
                default -> "Your " + run.size() + " weigh-ins from " + Fmt.range(first.date(), last.date());
            };
        }
    }

    /**
     * A weight change faster than fat alone goes, as the sheet names it.
     *
     * @param change the change itself
     * @param own whether it's these days' own, not one from just before them
     */
    record FastSaid(FastChange change, boolean own) {

        boolean rising() {
            return change.change() > 0;
        }
    }

    /**
     * The fast change to name, when weigh-ins moved faster than fat alone goes ({@code
     * bmr.fastestChangePct} of body weight a week), by more than their own swing could show: over
     * these days, or over a look-back just before them that the water is still settling from (§5.3).
     * Only when it's what stands between the days and the figure: falling weight reads high.
     */
    static Optional<FastSaid> fastSaid(BmrPoint b) {
        FastChange fast = b.fastChange();
        if (b.observed() == null || fast == null || fast.beyond() <= 0 || b.weighInSwing() == null) {
            return Optional.empty();
        }
        // These days' own change is the one to name when it's fast itself; otherwise the earlier one.
        double clear = 2 * Math.sqrt(2) * b.weighInSwing();
        FastChange own =
                new FastChange(b.periodFrom(), b.periodTo(), b.periodDays(), b.weightChange(), b.fastestChange());
        boolean ownIsFast = own.beyond() > 0 && Math.abs(own.change()) > clear;
        FastChange said = ownIsFast ? own : fast;
        double change = said.change();
        if (Math.abs(change) <= clear || said.days() <= 0) {
            return Optional.empty();
        }
        if (b.previous() != null) {
            boolean waterSide = (change < 0) == (b.observed() > b.previous());
            if (!waterSide || RestingBurnSum.inLine(b)) {
                return Optional.empty();
            }
        }
        return Optional.of(new FastSaid(said, ownIsFast));
    }

    /**
     * The note on a weight change faster than fat alone goes. The kilos beyond that rate are water,
     * which the sum can't tell from fat: it puts resting burn too high (weight falling) or too low
     * (rising), so the method counts these days for less. The note gives the cause and leaves what
     * follows to the why and the next step, so one step has one reason. The change is the one read
     * along the line, to the hundredth the equation shows it, so the sheet has one size for it; and
     * the fastest fat goes is given as a rate, which can't be taken for how much of the change was
     * fat.
     */
    static Optional<String> fastChangeNote(BmrPoint b) {
        return fastSaid(b).map(said -> {
            FastChange change = said.change();
            boolean fell = change.change() < 0;
            String moved = "Your weight " + (fell ? "fell " : "rose ")
                    + BodyUnit.weight(Math.abs(Explainer.r2(change.change())), 2) + " in ";
            String fat = " Body fat rarely changes faster than about "
                    + BodyUnit.weight(change.fastest() / change.days() * 7, 1) + " a week, so some of that ";
            String puts = "makes these days put it too " + (fell ? "high" : "low") + ".";
            return said.own()
                    ? moved + Fmt.count(change.days(), "day") + ", along the line through your weigh-ins." + fat
                            + "is likely water, which " + puts
                    : moved + "the " + Fmt.count(change.days(), "day") + " to " + Fmt.dayLong(change.to()) + "." + fat
                            + "was likely water, which still " + puts;
        });
    }

    /**
     * Said when the weight trend (§5.2) disagrees with the weigh-ins used. Either it sits to one side
     * of every one of them, by {@link #TREND_OFF_SWINGS} swings or more on average; or, read from it,
     * the weight change would put these days further off than both the figure's give or take and
     * their own. The weigh-ins are measurements and the trend is a slow average of them and older
     * ones, so it's the one that's behind, and the note says so. Not said of a sum far from the
     * figure: there it's the weigh-ins or the log that need a look, and the line through them may be
     * what's out.
     */
    private static Optional<String> trendNote(BmrPoint b, EngineParams p) {
        TrendCheck trend = b.trend();
        if (trend == null || b.observed() == null || b.held() || RestingBurnSum.far(b)) {
            return Optional.empty();
        }
        String behind = " It's the trend that's behind, not the weigh-ins: it's an average that still leans on older"
                + " ones, so it isn't used here.";
        if (trend.off()
                && trend.gap() != null
                && b.weighInSwing() != null
                && Math.abs(trend.gap()) >= TREND_OFF_SWINGS * b.weighInSwing()) {
            // How far isn't said: the picture of the weigh-ins draws the trend beside them, and an
            // average gap over the days never matches the gap a reader sees today.
            String now = trend.now() == null ? "" : ", now " + BodyUnit.weight(trend.now(), 1) + ",";
            return Optional.of("Your weight trend" + now + " is " + (trend.gap() > 0 ? "below" : "above")
                    + " every one of these weigh-ins." + behind);
        }
        // Across a step in the weigh-ins the trend's change takes the step in, which is no lag.
        if (trend.change() == null
                || b.weightChange() == null
                || b.periodDays() == null
                || b.segments().size() != 1) {
            return Optional.empty();
        }
        // How far apart the two weight changes put these days, kcal a day.
        double apart = p.bmrKcalPerKg() * Math.abs(trend.change() - b.weightChange()) / b.periodDays();
        double either = Math.max(b.observedSd(), b.estimateSd() == null ? 0 : b.estimateSd());
        if (apart <= either) {
            return Optional.empty();
        }
        return Optional.of("Your weight trend " + moved(trend.change()) + " over these days, where your weigh-ins "
                + moved(b.weightChange()) + "." + behind);
    }

    /**
     * The note on the weight trend as the sheet says it. Not beside the note on a fast change: that
     * one says how much of the weigh-ins' change to believe, this one says to believe the weigh-ins,
     * and read together they pull opposite ways. A trend lagging a fast change is what a trend does.
     */
    static Optional<String> trendSaid(BmrPoint b, EngineParams p) {
        return fastChangeNote(b).isPresent() ? Optional.empty() : trendNote(b, p);
    }

    private static String moved(double kg) {
        String by = BodyUnit.weight(Math.abs(kg), 1);
        return Math.abs(kg) < 0.05 ? "held level" : (kg > 0 ? "rose " : "fell ") + by;
    }

    /**
     * What goes with the picture of the days: why a day filled in later doesn't count, what the days
     * not logged do to the answer, and why a long run of them is left out. How many there are of each
     * is in the picture.
     */
    static List<String> dayNotes(Snapshot snapshot, BmrPoint b, EngineParams p, Days days) {
        if (b.periodDays() == null) {
            return List.of();
        }
        List<String> notes = new ArrayList<>();
        int filled = days.filledLater();
        int notLogged = days.count(BmrDayKind.NOT_LOGGED);
        if (filled > 0) {
            notes.add(
                    filled == 1
                            ? "The day filled in later isn't counted: it's an estimate, and may be worked out from your"
                                    + " resting burn itself."
                            : "Days filled in later aren't counted: they're estimates, and some are worked out from your"
                                    + " resting burn itself.");
        }
        int stoodIn = filled + notLogged;
        if (b.observed() != null && stoodIn > 0) {
            String which = filled > 0 ? "that don't count" : "not logged";
            notes.add(
                    stoodIn == 1
                            ? "The one day " + which + " is taken to be like the ones that "
                                    + (filled > 0 ? "do" : "are") + ", which widens the give or take."
                            : "The " + stoodIn + " days " + which + " are taken to be like the ones that "
                                    + (filled > 0 ? "do" : "are") + ", which widens the give or take.");
        }
        // A run of days between two stretches of the line that's left out because it wasn't logged.
        List<Segment> segments = b.segments();
        for (int i = 1; i < segments.size(); i++) {
            LocalDate from = segments.get(i - 1).to();
            LocalDate to = segments.get(i).from();
            int run = (int) ChronoUnit.DAYS.between(from, to);
            int unlogged = 0;
            for (LocalDate d = from; d.isBefore(to); d = d.plusDays(1)) {
                DayInput input = snapshot.inputs().get(d);
                unlogged += input == null || input.evidenceWeight(p) <= 0 ? 1 : 0;
            }
            if (unlogged > EvidenceBmr.STAND_IN_DAYS) {
                // Named by the weigh-ins at each end, as every stretch on the sheet is, so the count
                // and the dates can be checked against each other and against the weigh-ins not used.
                notes.add((unlogged == run ? "The " + run + " days" : "Most of the " + run + " days")
                        + " between your weigh-ins on " + Fmt.between(from, to) + " " + days.notCounted(from, to)
                        + ". That's too many to take as being like the days around them, so they're left out.");
            } else if (run > 0) {
                notes.add(
                        run == 1
                                ? "The day across the step is left out: there's no weight change to read over it."
                                : "The " + run + " days across the step are left out: there's no weight change to"
                                        + " read over them.");
            }
        }
        return notes;
    }

    /** Why there's no starting figure, and the quickest way to one. */
    static String noStartingFigureNote(boolean needsProfile) {
        return needsProfile
                ? "There's no usual figure to steady it: add your height, date of birth and sex to your profile, or"
                        + " set a starting figure in Calculations."
                : "There's no starting figure yet: it's worked out from your height, age, sex and weight, and there's"
                        + " no weigh-in to take your weight from.";
    }
}
