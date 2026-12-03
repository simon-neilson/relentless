package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.WeightSource;
import app.relentless.engine.BodyProfile;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.EvidenceBmr.Place;
import app.relentless.engine.Reading;
import app.relentless.stats.ExplainApi.BmrDay;
import app.relentless.stats.ExplainApi.BmrDayKind;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.InputDay;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the resting burn sheet is written from (FR-TRD-06): the equation's terms as every screen shows
 * them, the days and weigh-ins behind the figure, how the day is spoken of, and what the sheet says
 * before it's laid out.
 */
final class RestingBurnFacts {

    /** How many notes the sheet shows under the why. The rest wait with the numbers. */
    private static final int NOTES_UP_FRONT = 2;

    private RestingBurnFacts() {}

    /** How a day is spoken of: today, or a day in the past. */
    record Told(boolean isToday) {

        String day() {
            return isToday ? "today" : "that day";
        }

        String before() {
            return isToday ? "yesterday" : "the day before";
        }
    }

    /**
     * What the sheet says, before it's laid out.
     *
     * @param why the reason, in two lines
     * @param next the one thing to do
     * @param notes every note there is, most worth saying first; the sheet shows the first {@link
     *     #NOTES_UP_FRONT} under the why
     * @param dayNotes what goes with the picture of the days
     * @param toCheck a weigh-in {@code next} asks to be checked, or null
     */
    record Sheet(List<String> why, String next, List<String> notes, List<String> dayNotes, BmrWeighIn toCheck) {

        List<String> upFront() {
            return notes.subList(0, Math.min(NOTES_UP_FRONT, notes.size()));
        }

        /** Everything said in a note anywhere on the sheet, for the list the full working keeps. */
        List<String> everyNote() {
            List<String> all = new ArrayList<>(notes);
            all.addAll(dayNotes);
            return all;
        }
    }

    /**
     * The equation's terms as every screen shows them, in whole kcal a day, so that the sheet's sum
     * always adds up and can be checked from the numbers on it. Eaten and active are rounded; the
     * weight change is worked from the kilos as they're shown, to a hundredth; and resting is what's
     * left. Each rounded on its own, the four could all be right and still not add up. Resting can
     * sit a few kcal from the engine's own sum this way, a small fraction of its give or take.
     *
     * @param eaten eaten, the mean of the days that count; null with none
     * @param active active burn over the same days
     * @param change the weight change, positive when weight rose
     * @param resting what's left: what the days say on their own; null when it can't be done
     * @param used the same as it counts: different only where the {@code windowed} method held it to
     *     the expected range
     */
    record Terms(Double eaten, Double active, Double change, Double resting, Double used) {

        static Terms of(BmrPoint b, EngineParams p) {
            Double eaten = RestingBurnWords.whole(b.meanIntake());
            Double active = RestingBurnWords.whole(b.meanActive());
            Double change = change(b, p);
            Double resting = b.observed() == null ? null : Double.valueOf(eaten - active - change);
            boolean asItIs = b.observed() != null && b.observed().equals(b.observedUsed());
            return new Terms(
                    eaten, active, change, resting, asItIs ? resting : RestingBurnWords.whole(b.observedUsed()));
        }

        /** The weight change as kcal a day, from the kilos as the sheet shows them. */
        private static Double change(BmrPoint b, EngineParams p) {
            if (b.weightChange() == null || b.periodDays() == null || b.periodDays() == 0) {
                return RestingBurnWords.whole(b.impliedBalance());
            }
            return BigDecimal.valueOf(Explainer.r2(b.weightChange()))
                    .multiply(BigDecimal.valueOf(p.bmrKcalPerKg()))
                    .divide(BigDecimal.valueOf(b.periodDays()), 0, RoundingMode.HALF_UP)
                    .doubleValue();
        }
    }

    /**
     * The days and weigh-ins behind the figure.
     *
     * @param inputs each day the sheet lists, with what it counted for: from the first day there's
     *     anything on, so someone who joined last week isn't shown three weeks of nothing
     * @param squares each day the weight change is read across, with what it counted as
     * @param loggedAtTheTime how many of those days were logged at the time, whether or not the line
     *     runs over them
     * @param used every weigh-in the day reads, oldest first; empty for a method that reads the
     *     weight trend
     * @param places where each of those stands with the line
     * @param weighIns the weigh-ins to draw as the ones the change is read from
     * @param offTheLine weigh-ins that are right as far as anyone can tell and not on the line
     * @param slips weigh-ins left out as slips: too far from the others to be a weight
     * @param strays weigh-ins left out as strays: out of line with the ones either side
     * @param lastWeighIn the latest measured weigh-in up to the day; null with none
     * @param profileComplete whether the profile has what a starting figure is worked out from, so
     *     only a weight can be missing
     * @param filled the days listed that were filled in later: complete, and none of it logged
     */
    record Days(
            List<InputDay> inputs,
            List<BmrDay> squares,
            Set<LocalDate> filled,
            int loggedAtTheTime,
            List<Reading> used,
            Map<LocalDate, Place> places,
            List<BmrWeighIn> weighIns,
            List<BmrWeighIn> offTheLine,
            List<BmrWeighIn> slips,
            List<StrayWeighIn> strays,
            LocalDate lastWeighIn,
            boolean profileComplete) {

        boolean weighedBefore() {
            return lastWeighIn != null;
        }

        int count(BmrDayKind kind) {
            return (int)
                    squares.stream().filter(square -> square.kind() == kind).count();
        }

        int filledLater() {
            return count(BmrDayKind.FILLED_LATER);
        }

        /** Whether every day from the line's first to its last is logged, not filled in later. */
        boolean everyDayLogged() {
            return !squares.isEmpty() && loggedAtTheTime == squares.size();
        }

        /** The last of the days that counts, or null with none. */
        LocalDate lastLogged() {
            return squares.reversed().stream()
                    .filter(square -> square.kind() == BmrDayKind.LOGGED)
                    .map(BmrDay::date)
                    .findFirst()
                    .orElse(null);
        }

        Place place(Reading reading) {
            return places.get(reading.date());
        }

        /** Every weigh-in left out as wrong, oldest first. */
        List<BmrWeighIn> leftOut() {
            List<BmrWeighIn> out = new ArrayList<>(slips);
            strays.forEach(stray -> out.add(stray.weighIn()));
            out.sort(Comparator.comparing(BmrWeighIn::date));
            return out;
        }

        /**
         * How many of the days count, in words, over their picture: with no sum for them to count
         * in, how many are logged. Null when the picture isn't worth drawing: every day counts, or
         * none does and there's nothing to say about why.
         */
        String squaresTitle(boolean sum, List<String> dayNotes) {
            int counted = count(BmrDayKind.LOGGED);
            if (squares.isEmpty() || counted == squares.size() || (counted == 0 && dayNotes.isEmpty())) {
                return null;
            }
            String of = counted + " of the " + squares.size() + " days ";
            return sum ? of + (counted == 1 ? "counts" : "count") : of + (counted == 1 ? "is" : "are") + " logged";
        }

        /**
         * Why the days from one date up to another don't count, to follow their name: they aren't
         * logged, or they were filled in later, which a person can't put right by logging more.
         */
        String notCounted(LocalDate from, LocalDate until) {
            long span = ChronoUnit.DAYS.between(from, until);
            long later = filled.stream()
                    .filter(date -> !date.isBefore(from) && date.isBefore(until))
                    .count();
            if (later == 0) {
                return "aren't logged";
            }
            return later >= span
                    ? "were filled in later, which is an estimate"
                    : "are either not logged or filled in later";
        }

        static Days of(Snapshot snapshot, BmrPoint b, EngineParams p, LocalDate day) {
            boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
            NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(snapshot.readings(SnapshotLoader.WEIGHT));
            Map<LocalDate, BmrDayKind> kinds = new HashMap<>();
            List<BmrDay> squares = new ArrayList<>();
            int loggedAtTheTime = 0;
            if (actuals && b.periodFrom() != null) {
                for (LocalDate d = b.periodFrom(); d.isBefore(b.periodTo()); d = d.plusDays(1)) {
                    LocalDate date = d;
                    DayInput input = snapshot.inputs().get(d);
                    boolean logged = input != null && input.evidenceWeight(p) > 0;
                    boolean onTheLine = b.segments().stream().anyMatch(segment -> segment.covers(date));
                    loggedAtTheTime += logged ? 1 : 0;
                    BmrDayKind kind = !onTheLine
                            ? BmrDayKind.LEFT_OUT
                            : logged
                                    ? BmrDayKind.LOGGED
                                    : input != null && input.intakeComplete()
                                            ? BmrDayKind.FILLED_LATER
                                            : BmrDayKind.NOT_LOGGED;
                    kinds.put(d, kind);
                    squares.add(new BmrDay(d, kind));
                }
            } else if (!actuals) {
                for (LocalDate d = b.windowFrom(); !d.isAfter(day); d = d.plusDays(1)) {
                    DayInput input = snapshot.inputs().get(d);
                    DayStatus status = snapshot.status(d);
                    boolean counts = input != null && input.weight(p) > 0;
                    loggedAtTheTime += counts && status != DayStatus.RECONSTRUCTED ? 1 : 0;
                    BmrDayKind kind = status == DayStatus.RECONSTRUCTED
                            ? BmrDayKind.FILLED_LATER
                            : counts
                                    ? BmrDayKind.LOGGED
                                    : status == DayStatus.OPEN ? BmrDayKind.OPEN : BmrDayKind.NOT_LOGGED;
                    kinds.put(d, kind);
                    squares.add(new BmrDay(d, kind));
                }
            }

            LocalDate first =
                    b.periodFrom() != null && b.periodFrom().isBefore(b.windowFrom()) ? b.periodFrom() : b.windowFrom();
            while (first.isBefore(day) && nothingOn(snapshot, first)) {
                first = first.plusDays(1);
            }
            List<InputDay> inputs = new ArrayList<>();
            Set<LocalDate> filled = new TreeSet<>();
            for (LocalDate d = first; !d.isAfter(day); d = d.plusDays(1)) {
                DayInput input = snapshot.inputs().get(d);
                DayResult dayResult = snapshot.timeline().on(d);
                if (input != null && input.intakeComplete() && input.evidenceWeight(p) <= 0) {
                    filled.add(d);
                }
                double w;
                if (input == null) {
                    w = 0;
                } else if (actuals) {
                    w = b.observed() != null && kinds.get(d) == BmrDayKind.LOGGED ? input.evidenceWeight(p) : 0;
                } else {
                    w = input.weight(p);
                }
                inputs.add(new InputDay(
                        d,
                        snapshot.status(d),
                        null,
                        input == null ? null : RestingBurnWords.r(input.intake()),
                        input == null ? null : RestingBurnWords.r(input.activeKcal(p)),
                        dayResult == null ? null : dayResult.weighIn(),
                        dayResult == null ? null : RestingBurnWords.r(dayResult.trendWeight()),
                        RestingBurnWords.r(w),
                        w > 0,
                        actuals
                                ? said(kinds.get(d), input, p, b.observed() != null)
                                : input == null
                                        ? "nothing logged"
                                        : input.intake() == null
                                                ? "no food logged"
                                                : Explainer.source(input.dayMix())));
            }
            LocalDate lastWeighIn = measured.floorKey(day);
            boolean profileComplete = hasProfile(snapshot.profile());
            if (actuals) {
                EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(measured, day, p);
                Map<LocalDate, Place> places = new HashMap<>();
                EvidenceBmr.placed(measured, snapshot.inputs(), day, p)
                        .forEach(placed -> places.put(placed.reading().date(), placed.place()));
                boolean line = !b.segments().isEmpty();
                List<BmrWeighIn> on = new ArrayList<>();
                List<BmrWeighIn> off = new ArrayList<>();
                for (Reading reading : read.used()) {
                    (line && places.get(reading.date()) != Place.ON_LINE ? off : on).add(point(reading));
                }
                return new Days(
                        inputs,
                        squares,
                        filled,
                        loggedAtTheTime,
                        read.used(),
                        places,
                        on,
                        off,
                        points(read.slips()),
                        read.strays().stream()
                                .map(stray -> new StrayWeighIn(point(stray.reading()), stray.off()))
                                .toList(),
                        lastWeighIn,
                        profileComplete);
            }
            // Every weigh-in over the days the weight trend's change is read across, which start a
            // day before the days it looks back over.
            List<BmrWeighIn> behindTheChange = new ArrayList<>();
            for (LocalDate d = first; !d.isAfter(day); d = d.plusDays(1)) {
                DayResult result = snapshot.timeline().on(d);
                if (result != null && result.weighIn() != null) {
                    behindTheChange.add(new BmrWeighIn(d, StatsApi.round(result.weighIn(), 2)));
                }
            }
            return new Days(
                    inputs,
                    squares,
                    filled,
                    loggedAtTheTime,
                    List.of(),
                    Map.of(),
                    behindTheChange,
                    List.of(),
                    List.of(),
                    List.of(),
                    lastWeighIn,
                    profileComplete);
        }

        /**
         * What a day is to the figure, in a word or two beside it in the list of days: whether it
         * counts, and why not when it doesn't. In the words the sheet's pictures use.
         *
         * @param kind what the day counted as among the days the weight change is read across; null
         *     for a day outside them
         * @param sum whether those days gave an answer of their own for a day to count in
         */
        private static String said(BmrDayKind kind, DayInput input, EngineParams p, boolean sum) {
            if (kind == BmrDayKind.LEFT_OUT) {
                return "left out";
            }
            if (input == null) {
                return "nothing logged";
            }
            if (input.status() == DayStatus.OPEN) {
                return "still open";
            }
            if (input.intake() == null) {
                return "no food logged";
            }
            if (input.evidenceWeight(p) <= 0) {
                return "filled in later";
            }
            if (kind == BmrDayKind.LOGGED) {
                return sum ? "counts" : "logged";
            }
            return "outside the weigh-ins read";
        }

        /** Whether a day has nothing at all on it: nothing logged, and no weigh-in. */
        private static boolean nothingOn(Snapshot snapshot, LocalDate d) {
            DayResult result = snapshot.timeline().on(d);
            return snapshot.inputs().get(d) == null && (result == null || result.weighIn() == null);
        }

        private static List<BmrWeighIn> points(List<Reading> readings) {
            return readings.stream().map(Days::point).toList();
        }

        static BmrWeighIn point(Reading reading) {
            return new BmrWeighIn(reading.date(), StatsApi.round(reading.value(), 2));
        }
    }

    /**
     * A weigh-in left out as a stray.
     *
     * @param off how far it sits from the middle of the weigh-ins either side, kg: positive above
     */
    record StrayWeighIn(BmrWeighIn weighIn, double off) {}

    /** Whether the profile has what a starting figure is worked out from, so only a weight can be missing. */
    static boolean hasProfile(BodyProfile profile) {
        return profile != null && profile.dateOfBirth() != null && profile.sex() != null && profile.heightCm() != null;
    }
}
