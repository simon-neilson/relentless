package app.relentless.backfill;

import app.relentless.nutrition.FoodEnergy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.Optional;

/**
 * Finds gaps in food logging that a weight change bounds, and works out a backfilled estimate for
 * each missing day (FR-BACK-08). Deterministic and free of the database, so every rule has a unit
 * test.
 *
 * <p>For a gap of n days:
 *
 * <ol>
 *   <li>The weight change is the least-squares slope of every weigh-in from {@code anchorDays} before
 *       the gap to {@code anchorDays} after it, so no single reading decides it. At least one
 *       weigh-in is needed on each side.
 *   <li>That gives a daily balance, ρ × slope. Water and glycogen make short gaps noisy, so it's
 *       blended with the recent smoothed balance: trust = min(1, n ÷ {@code fullTrustDays}), and the
 *       result is capped at ±{@code maxDailyBalance}.
 *   <li>Each day's food is Estimated BMR + that day's activity + the balance, less anything already
 *       logged. Recorded activity is used as it is; a day with none gets the everyday movement of the
 *       {@code typicalDays} before the gap: their active kcal with every session's burn left out,
 *       because a session that wasn't recorded isn't assumed (FR-TRN-45).
 *   <li>Macros follow the person's own split over their last {@code typicalDays} logged days before
 *       the gap, scaled so calories follow from the macros exactly as for any food (FR-FOOD-01).
 * </ol>
 */
public final class GapEstimator {

    /** The split used when there are too few logged days to learn one: share of kcal. */
    static final double DEFAULT_PROTEIN = 0.25;

    static final double DEFAULT_CARBS = 0.45;
    static final double DEFAULT_FAT = 0.30;

    /** Logged days needed before the person's own macro split is used. */
    static final int MIN_SPLIT_DAYS = 3;

    /** How far back the macro split looks for logged days. */
    static final int SPLIT_LOOKBACK_DAYS = 365;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private GapEstimator() {}

    /**
     * The settings that shape the estimate ({@code backfill.*}, Appendix B).
     *
     * @param lookbackDays how far back gaps are looked for
     * @param anchorDays days either side of a gap whose weigh-ins set the weight change
     * @param fullTrustDays the gap length at which the weight change is fully trusted
     * @param maxDailyBalance the largest daily deficit or surplus assumed, in kcal
     * @param partialShare a day with less food logged than this share of its burn is part of a gap
     * @param typicalDays days before a gap that set typical activity and the macro split
     * @param kcalPerKg ρ, {@code bmr.kcalPerKg}
     * @param gramsPerDrink grams of alcohol in a standard drink
     * @param maxAnchorDays how far from a gap the nearest weigh-in may be when none is within {@code
     *     anchorDays}: {@code anchorDays} for the Log's prompt, wider for the whole history
     */
    public record Params(
            int lookbackDays,
            int anchorDays,
            int fullTrustDays,
            double maxDailyBalance,
            double partialShare,
            int typicalDays,
            double kcalPerKg,
            double gramsPerDrink,
            int maxAnchorDays) {}

    /** A day's food totals; nulls count as zero. */
    public record Nutrition(
            double proteinG, double carbsG, double fatG, double sugarG, double fibreG, double alcoholStd) {}

    /**
     * What's known about one day.
     *
     * @param foodKcal food logged, or null when none was
     * @param nutrition the food's macro totals, or null when none was logged
     * @param activeKcal the active kcal the energy model uses that day, or null when none was recorded
     * @param steps the day's effective steps, or null
     * @param bmr Estimated BMR that day, or null
     * @param balanceSmoothed the smoothed daily balance that day, or null
     * @param sessionKcal the burn of the day's sessions (gym sessions, workouts a device recorded and
     *     workouts logged in chat), or null when there were none
     */
    public record DayFacts(
            Double foodKcal,
            Nutrition nutrition,
            Double activeKcal,
            Double steps,
            Double bmr,
            Double balanceSmoothed,
            Double sessionKcal) {

        /** A day with no sessions. */
        public DayFacts(
                Double foodKcal,
                Nutrition nutrition,
                Double activeKcal,
                Double steps,
                Double bmr,
                Double balanceSmoothed) {
            this(foodKcal, nutrition, activeKcal, steps, bmr, balanceSmoothed, null);
        }

        /**
         * The day's everyday movement: its active kcal with every session's burn left out, never
         * below zero, or null when no activity was recorded. A session with no record isn't assumed
         * on a gap day, so its burn never reaches the everyday movement (FR-BACK-08, FR-TRN-45).
         */
        public Double everydayKcal() {
            if (activeKcal == null) {
                return null;
            }
            return Math.max(0, activeKcal - (sessionKcal == null ? 0 : Math.max(0, sessionKcal)));
        }
    }

    public record WeighIn(LocalDate date, double kg) {}

    /**
     * @param today the current day, which is never part of a gap but can bound one
     * @param firstUse the first day the person used the app (FR-BACK-07); nothing before it is a gap
     * @param days the facts of each day that has any; a missing day has none
     * @param weighIns the first weigh-in of each day, in date order
     */
    public record Inputs(
            LocalDate today,
            LocalDate firstUse,
            NavigableMap<LocalDate, DayFacts> days,
            List<WeighIn> weighIns,
            Params params) {}

    /**
     * The weight change across a gap.
     *
     * @param weighIns how many went into the fit
     * @param kgPerDay the fitted slope
     */
    public record WeightFit(int weighIns, LocalDate first, LocalDate last, double kgPerDay) {}

    /**
     * The macro split used, as grams per kcal, so any kcal scales to grams whose calories add back up
     * to it.
     *
     * @param daysUsed logged days it was learned from; 0 for the default split
     */
    public record MacroSplit(
            int daysUsed,
            double proteinPerKcal,
            double carbsPerKcal,
            double fatPerKcal,
            double sugarPerKcal,
            double fibrePerKcal,
            double alcoholStdPerKcal) {

        boolean isDefault() {
            return daysUsed == 0;
        }
    }

    /** Where a day's activity figure came from. */
    public enum ActivityBasis {
        /** Recorded that day: the watch, a gym session or a logged activity. */
        RECORDED,
        /** Nothing was recorded, so the typical day before the gap. */
        TYPICAL,
        /** Nothing recorded, and no typical figure to use. */
        NONE
    }

    /** A backfilled food estimate, for the amount eaten. */
    public record Food(
            BigDecimal kcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd) {}

    /** A backfilled activity, for a day with none recorded. */
    public record Activity(Integer steps, BigDecimal activeKcal) {}

    /**
     * One day of a gap.
     *
     * @param loggedKcal food already logged
     * @param activeKcal the activity counted in the burn
     * @param burn Estimated BMR + activity
     * @param target what the weight change says was eaten: burn + balance
     * @param food the estimate, or null when what's logged already covers it
     * @param activity the typical activity added, or null when activity was recorded or there's none
     * @param foodWorking how the food estimate was worked out, line by line
     * @param activityWorking how the activity estimate was worked out
     */
    public record DayEstimate(
            LocalDate date,
            double loggedKcal,
            double activeKcal,
            ActivityBasis activityBasis,
            double burn,
            double target,
            Food food,
            Activity activity,
            List<String> foodWorking,
            List<String> activityWorking) {}

    /**
     * A gap and its estimate.
     *
     * @param weightBalance ρ × the fitted slope, in kcal a day
     * @param recentBalance the smoothed balance on the day before the gap, or null when there's none
     * @param trust the weight change's share of the balance, min(1, n ÷ fullTrustDays)
     * @param balance the daily balance used, after blending and the cap
     * @param capped whether the cap applied
     * @param bmr Estimated BMR on the day before the gap
     */
    public record Gap(
            LocalDate from,
            LocalDate to,
            WeightFit weight,
            double weightBalance,
            Double recentBalance,
            double trust,
            double balance,
            boolean capped,
            double bmr,
            MacroSplit split,
            Double typicalActiveKcal,
            Double typicalSteps,
            List<DayEstimate> days) {

        public int length() {
            return (int) ChronoUnit.DAYS.between(from, to) + 1;
        }
    }

    /** The gaps that can be backfilled, newest first. */
    public static List<Gap> gaps(Inputs in) {
        Params p = in.params();
        LocalDate scanStart = in.today().minusDays(p.lookbackDays());
        if (in.firstUse() != null && in.firstUse().isAfter(scanStart)) {
            scanStart = in.firstUse();
        }
        List<Gap> gaps = new ArrayList<>();
        LocalDate runStart = null;
        for (LocalDate d = scanStart.plusDays(1); !d.isAfter(in.today()); d = d.plusDays(1)) {
            boolean missing = d.isBefore(in.today()) && needsFood(in, d);
            if (missing && runStart == null) {
                runStart = d;
            } else if (!missing && runStart != null) {
                estimate(in, runStart, d.minusDays(1), scanStart).ifPresent(gaps::add);
                runStart = null;
            }
        }
        return gaps.reversed();
    }

    /** No food logged, or less than {@code partialShare} of the day's burn. */
    static boolean needsFood(Inputs in, LocalDate d) {
        DayFacts f = in.days().get(d);
        if (f == null || f.foodKcal() == null) {
            return true;
        }
        if (f.bmr() == null) {
            return false;
        }
        double burn = f.bmr() + (f.activeKcal() == null ? 0 : f.activeKcal());
        return f.foodKcal() < in.params().partialShare() * burn;
    }

    private static boolean hasFood(Inputs in, LocalDate d) {
        DayFacts f = in.days().get(d);
        return f != null && f.foodKcal() != null;
    }

    private static Optional<Gap> estimate(Inputs in, LocalDate from, LocalDate to, LocalDate scanStart) {
        Params p = in.params();
        LocalDate before = from.minusDays(1);
        LocalDate after = to.plusDays(1);
        if (before.isBefore(scanStart) || !hasFood(in, before) || after.isAfter(in.today()) || !hasFood(in, after)) {
            return Optional.empty();
        }
        Optional<WeightFit> fit = fit(in.weighIns(), from, to, p.anchorDays(), p.maxAnchorDays(), in.today());
        Optional<Double> bmr = latest(in, before, DayFacts::bmr);
        if (fit.isEmpty() || bmr.isEmpty()) {
            return Optional.empty();
        }
        int n = (int) ChronoUnit.DAYS.between(from, after);
        double weightBalance = p.kcalPerKg() * fit.get().kgPerDay();
        DayFacts beforeFacts = in.days().get(before);
        Double recent = beforeFacts == null ? null : beforeFacts.balanceSmoothed();
        double trust = Math.min(1.0, n / (double) Math.max(1, p.fullTrustDays()));
        double blended = trust * weightBalance + (1 - trust) * (recent == null ? 0 : recent);
        double balance = Math.max(-p.maxDailyBalance(), Math.min(p.maxDailyBalance(), blended));
        boolean capped = Math.abs(blended) > p.maxDailyBalance();

        LocalDate typicalFrom = from.minusDays(p.typicalDays());
        Double typicalActive = mean(in, typicalFrom, before, DayFacts::everydayKcal);
        Double typicalSteps = mean(in, typicalFrom, before, DayFacts::steps);
        MacroSplit split = split(in, before, p.typicalDays());

        Gap shell = new Gap(
                from,
                to,
                fit.get(),
                weightBalance,
                recent,
                trust,
                balance,
                capped,
                bmr.get(),
                split,
                typicalActive,
                typicalSteps,
                List.of());
        List<DayEstimate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.add(day(in, shell, d));
        }
        return Optional.of(new Gap(
                from,
                to,
                fit.get(),
                weightBalance,
                recent,
                trust,
                balance,
                capped,
                bmr.get(),
                split,
                typicalActive,
                typicalSteps,
                List.copyOf(days)));
    }

    private static DayEstimate day(Inputs in, Gap gap, LocalDate d) {
        Params p = in.params();
        DayFacts f = in.days().get(d);
        double logged = f == null || f.foodKcal() == null ? 0 : f.foodKcal();
        Double recorded = f == null ? null : f.activeKcal();
        ActivityBasis basis;
        double active;
        if (recorded != null) {
            basis = ActivityBasis.RECORDED;
            active = recorded;
        } else if (gap.typicalActiveKcal() != null) {
            basis = ActivityBasis.TYPICAL;
            active = gap.typicalActiveKcal();
        } else {
            basis = ActivityBasis.NONE;
            active = 0;
        }
        double burn = gap.bmr() + active;
        double target = Math.max(0, burn + gap.balance());
        double needed = target - logged;
        Food food = needed >= 1 ? food(needed, gap.split(), p.gramsPerDrink()) : null;

        Activity activity = null;
        List<String> activityWorking = List.of();
        if (basis == ActivityBasis.TYPICAL) {
            Integer steps = gap.typicalSteps() == null ? null : (int) Math.round(gap.typicalSteps());
            activity = new Activity(steps, BigDecimal.valueOf(Math.round(active)));
            activityWorking = List.of("Nothing was recorded this day, so it's your everyday movement over the "
                    + p.typicalDays() + " days before the gap: "
                    + (steps == null ? "" : kcal(steps) + " steps and ")
                    + kcal(active) + " active kcal, with your workouts left out.");
        }

        List<String> working = new ArrayList<>();
        working.add(weightLine(gap, p));
        working.add(smoothingLine(gap));
        working.add("Burn: resting burn " + kcal(gap.bmr()) + " + activity " + kcal(active) + " kcal ("
                + switch (basis) {
                    case RECORDED -> "recorded";
                    case TYPICAL -> "your everyday movement";
                    case NONE -> "none recorded";
                }
                + ") = " + kcal(burn) + " kcal.");
        String eaten = "Eaten: " + kcal(burn) + (gap.balance() < 0 ? " − " : " + ") + kcal(Math.abs(gap.balance()))
                + " = " + kcal(target) + " kcal.";
        if (logged > 0) {
            eaten += food == null
                    ? " " + kcal(logged) + " kcal was logged, which covers it."
                    : " " + kcal(logged) + " kcal was logged, so "
                            + kcal(food.kcal().doubleValue()) + " kcal is estimated.";
        }
        working.add(eaten);
        working.add(splitLine(gap.split(), p));
        return new DayEstimate(
                d, logged, active, basis, burn, target, food, activity, List.copyOf(working), activityWorking);
    }

    /** Grams of each macro for {@code kcal}, with the calories worked out from them (FR-FOOD-01). */
    static Food food(double kcal, MacroSplit s, double gramsPerDrink) {
        BigDecimal protein = grams(kcal * s.proteinPerKcal());
        BigDecimal carbs = grams(kcal * s.carbsPerKcal());
        BigDecimal fat = grams(kcal * s.fatPerKcal());
        BigDecimal sugar = s.sugarPerKcal() > 0 ? grams(kcal * s.sugarPerKcal()) : null;
        BigDecimal fibre = s.fibrePerKcal() > 0 ? grams(kcal * s.fibrePerKcal()) : null;
        BigDecimal alcohol = s.alcoholStdPerKcal() > 0
                ? BigDecimal.valueOf(Math.min(100, kcal * s.alcoholStdPerKcal()))
                        .setScale(2, RoundingMode.HALF_EVEN)
                : null;
        BigDecimal energy = FoodEnergy.kcal(protein, carbs, fat, fibre, alcohol, BigDecimal.valueOf(gramsPerDrink));
        return new Food(energy, protein, carbs, fat, sugar, fibre, alcohol);
    }

    private static BigDecimal grams(double g) {
        return BigDecimal.valueOf(Math.min(2000, g)).setScale(1, RoundingMode.HALF_EVEN);
    }

    /** The least-squares slope of the weigh-ins around a gap, or empty without one on each side. */
    static Optional<WeightFit> fit(
            List<WeighIn> weighIns, LocalDate from, LocalDate to, int anchorDays, int maxAnchorDays, LocalDate today) {
        LocalDate windowFrom = from.minusDays(anchorDays);
        LocalDate windowTo = to.plusDays(1 + anchorDays);
        // With no weigh-in that close, the nearest one within maxAnchorDays widens the window.
        LocalDate fromLimit = windowFrom;
        LocalDate toLimit = windowTo;
        boolean beforeClose = weighIns.stream()
                .anyMatch(w -> !w.date().isBefore(fromLimit) && !w.date().isAfter(from));
        if (!beforeClose) {
            LocalDate farthest = from.minusDays(Math.max(anchorDays, maxAnchorDays));
            Optional<LocalDate> nearest = weighIns.stream()
                    .map(WeighIn::date)
                    .filter(d -> !d.isAfter(from) && !d.isBefore(farthest))
                    .max(java.util.Comparator.naturalOrder());
            if (nearest.isPresent()) {
                windowFrom = nearest.get();
            }
        }
        boolean afterClose = weighIns.stream()
                .anyMatch(w -> w.date().isAfter(to) && !w.date().isAfter(toLimit));
        if (!afterClose) {
            LocalDate farthest = to.plusDays(1 + Math.max(anchorDays, maxAnchorDays));
            Optional<LocalDate> nearest = weighIns.stream()
                    .map(WeighIn::date)
                    .filter(d -> d.isAfter(to) && !d.isAfter(farthest))
                    .min(java.util.Comparator.naturalOrder());
            if (nearest.isPresent()) {
                windowTo = nearest.get();
            }
        }
        LocalDate first = windowFrom;
        LocalDate last = windowTo;
        List<WeighIn> used = weighIns.stream()
                .filter(w -> !w.date().isBefore(first)
                        && !w.date().isAfter(last)
                        && !w.date().isAfter(today))
                .toList();
        boolean beforeSide = used.stream().anyMatch(w -> !w.date().isAfter(from));
        boolean afterSide = used.stream().anyMatch(w -> w.date().isAfter(to));
        if (!beforeSide || !afterSide) {
            return Optional.empty();
        }
        double meanX =
                used.stream().mapToLong(w -> w.date().toEpochDay()).average().orElseThrow();
        double meanY = used.stream().mapToDouble(WeighIn::kg).average().orElseThrow();
        double sxy = 0;
        double sxx = 0;
        for (WeighIn w : used) {
            double dx = w.date().toEpochDay() - meanX;
            sxy += dx * (w.kg() - meanY);
            sxx += dx * dx;
        }
        return Optional.of(new WeightFit(
                used.size(), used.getFirst().date(), used.getLast().date(), sxy / sxx));
    }

    /**
     * The person's own split over their last {@code typicalDays} logged days before a gap, or the
     * default with too few. It counts logged days, not calendar days, looking back up to
     * {@link #SPLIT_LOOKBACK_DAYS}: a gap after a sparse stretch would otherwise learn the split from
     * a handful of untypical days.
     */
    static MacroSplit split(Inputs in, LocalDate before, int typicalDays) {
        double protein = 0;
        double carbs = 0;
        double fat = 0;
        double sugar = 0;
        double fibre = 0;
        double alcohol = 0;
        int days = 0;
        LocalDate earliest = before.minusDays(SPLIT_LOOKBACK_DAYS - 1L);
        for (DayFacts f :
                in.days().subMap(earliest, true, before, true).descendingMap().values()) {
            if (days >= typicalDays) {
                break;
            }
            if (f.foodKcal() == null || f.nutrition() == null) {
                continue;
            }
            Nutrition n = f.nutrition();
            protein += n.proteinG();
            carbs += n.carbsG();
            fat += n.fatG();
            sugar += n.sugarG();
            fibre += n.fibreG();
            alcohol += n.alcoholStd();
            days++;
        }
        double energy =
                4 * protein + 4 * carbs + 9 * fat + 2 * fibre + 7 * in.params().gramsPerDrink() * alcohol;
        if (days < MIN_SPLIT_DAYS || energy <= 0) {
            return new MacroSplit(0, DEFAULT_PROTEIN / 4, DEFAULT_CARBS / 4, DEFAULT_FAT / 9, 0, 0, 0);
        }
        return new MacroSplit(
                days, protein / energy, carbs / energy, fat / energy, sugar / energy, fibre / energy, alcohol / energy);
    }

    private static Double mean(
            Inputs in, LocalDate from, LocalDate to, java.util.function.Function<DayFacts, Double> f) {
        double sum = 0;
        int count = 0;
        for (DayFacts facts : in.days().subMap(from, true, to, true).values()) {
            Double value = f.apply(facts);
            if (value != null) {
                sum += value;
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    /** The value on the day, or the latest before it. */
    private static Optional<Double> latest(Inputs in, LocalDate on, java.util.function.Function<DayFacts, Double> f) {
        for (var e : in.days().headMap(on, true).descendingMap().entrySet()) {
            Double value = f.apply(e.getValue());
            if (value != null) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }

    // --- The working, in plain words (each line at most 200 characters) ---

    private static String weightLine(Gap gap, Params p) {
        WeightFit w = gap.weight();
        double kgPerDay = w.kgPerDay();
        String change = Math.abs(kgPerDay) < 0.005
                ? "held steady"
                : (kgPerDay < 0 ? "fell " : "rose ") + String.format(Locale.ROOT, "%.2f", Math.abs(kgPerDay))
                        + " kg a day";
        return "Weight " + change + " across " + w.weighIns() + " weigh-ins (" + DAY.format(w.first()) + " to "
                + DAY.format(w.last()) + "): " + balance(gap.weightBalance()) + " at " + kcal(p.kcalPerKg())
                + " kcal per kg.";
    }

    private static String smoothingLine(Gap gap) {
        int weightShare = (int) Math.round(gap.trust() * 100);
        String line;
        if (weightShare >= 100) {
            line = "A " + gap.length() + "-day gap is long enough to use the weight change as it is";
        } else {
            line = "A " + gap.length() + "-day gap uses " + weightShare + "% weight change and " + (100 - weightShare)
                    + "% your recent average ("
                    + (gap.recentBalance() == null ? "none yet, so even" : balance(gap.recentBalance())) + ")";
        }
        line += ": " + balance(gap.balance()) + (gap.capped() ? ", the most it assumes." : ".");
        return line;
    }

    private static String splitLine(MacroSplit s, Params p) {
        if (s.isDefault()) {
            return "Macros: a standard split of 25% protein, 45% carbs and 30% fat, with too few logged days to use"
                    + " yours.";
        }
        String line = "Macros: your split over your last " + s.daysUsed() + " logged days before the gap: "
                + pct(4 * s.proteinPerKcal()) + " protein, " + pct(4 * s.carbsPerKcal()) + " carbs, "
                + pct(9 * s.fatPerKcal()) + " fat";
        double alcohol = 7 * p.gramsPerDrink() * s.alcoholStdPerKcal();
        double fibre = 2 * s.fibrePerKcal();
        if (fibre >= 0.005) {
            line += ", " + pct(fibre) + " fibre";
        }
        if (alcohol >= 0.005) {
            line += ", " + pct(alcohol) + " alcohol";
        }
        return line + ".";
    }

    private static String pct(double share) {
        return Math.round(share * 100) + "%";
    }

    private static String balance(double kcalPerDay) {
        long rounded = Math.round(kcalPerDay);
        if (rounded == 0) {
            return "even";
        }
        return (rounded < 0 ? "a deficit of " : "a surplus of ") + kcal(Math.abs(kcalPerDay)) + " kcal a day";
    }

    static String kcal(double value) {
        return String.format(Locale.ROOT, "%,d", Math.round(value));
    }
}
