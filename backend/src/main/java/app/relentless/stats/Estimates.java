package app.relentless.stats;

import app.relentless.engine.BodyProfile;
import app.relentless.engine.Reading;
import app.relentless.stats.EstimateCatalog.Equation;
import app.relentless.stats.EstimateCatalog.Form;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Works out an equation's estimates from measurements and the profile (FR-MEAS-06). Pure: the
 * readings come in, the estimates go out. A day has an estimate only when every measurement it needs
 * was taken that day; nothing is filled in or carried forward (FR-MEAS-03).
 */
public final class Estimates {

    private Estimates() {}

    /**
     * One input as it went in.
     *
     * @param coefficient what it's multiplied by, or null in a ratio
     * @param measuredOn the day of the reading it came from, or null for age and height
     * @param contribution coefficient × value, or null in a ratio
     */
    public record Term(String input, Double coefficient, double value, LocalDate measuredOn, Double contribution) {}

    /** Why an estimate is shown with a note. */
    public enum Caution {
        /** Older than the equation was made for. */
        OUTSIDE_AGES,
        /** A BMI outside the range the equation was made for. */
        OUTSIDE_BMIS,
        /** The equation gave less than zero, shown as zero. */
        BELOW_ZERO
    }

    /**
     * One day's estimate.
     *
     * @param low the bottom of the error band, never below zero; null when the equation has none
     * @param high the top of the error band, or null
     * @param constant the equation's constant, or 0 in a ratio
     */
    public record Point(
            LocalDate date,
            double value,
            Double low,
            Double high,
            List<Term> terms,
            double constant,
            List<Caution> cautions) {}

    /**
     * What's missing for an equation to have an estimate.
     *
     * @param profile the profile facts it needs that aren't there: sex, dateOfBirth or height
     * @param measurements the measurement types with no reading yet
     * @param noDayWithAll every type has a reading, but never all on the same day
     * @param underAge younger than the equation was made for
     */
    public record Needs(List<String> profile, List<String> measurements, boolean noDayWithAll, boolean underAge) {

        public boolean nothing() {
            return profile.isEmpty() && measurements.isEmpty() && !noDayWithAll && !underAge;
        }
    }

    /**
     * Every day's estimate, in date order.
     *
     * @param readings each measurement input's readings, one per day
     * @param weights weigh-ins, one per day, for BMI
     * @param weightDays how far from the day a weigh-in can be for BMI
     */
    public static List<Point> compute(
            Equation equation,
            BodyProfile profile,
            Map<String, List<Reading>> readings,
            List<Reading> weights,
            int weightDays) {
        Map<String, Double> coefficients = coefficients(equation, profile);
        if (coefficients == null || !hasProfile(equation, profile, coefficients)) {
            return List.of();
        }
        List<String> measured = equation.measurementInputs();
        Map<String, TreeMap<LocalDate, Reading>> byDay = new java.util.HashMap<>();
        NavigableSet<LocalDate> days = null;
        for (String key : measured) {
            TreeMap<LocalDate, Reading> map = new TreeMap<>();
            for (Reading reading : Reading.firstPerDay(readings.getOrDefault(key, List.of()))) {
                map.put(reading.date(), reading);
            }
            byDay.put(key, map);
            if (days == null) {
                days = new TreeSet<>(map.keySet());
            } else {
                days.retainAll(map.keySet());
            }
        }
        if (days == null) {
            return List.of();
        }
        TreeMap<LocalDate, Reading> weighIns = new TreeMap<>();
        for (Reading reading : Reading.firstPerDay(weights)) {
            weighIns.put(reading.date(), reading);
        }
        List<Point> points = new ArrayList<>();
        for (LocalDate day : days) {
            Point point = point(equation, profile, coefficients, byDay, weighIns, weightDays, day);
            if (point != null) {
                points.add(point);
            }
        }
        return points;
    }

    /** What stops the equation having an estimate, given what's been logged so far. */
    public static Needs needs(
            Equation equation,
            BodyProfile profile,
            Map<String, List<Reading>> readings,
            List<Point> points,
            LocalDate today) {
        List<String> missingProfile = new ArrayList<>();
        if (equation.form() == Form.LINEAR && profile.sex() == null) {
            missingProfile.add("sex");
        }
        if (needsAge(equation, coefficients(equation, profile)) && profile.dateOfBirth() == null) {
            missingProfile.add("dateOfBirth");
        }
        if ((equation.inputs().contains("height") || equation.inputs().contains("bmi")) && profile.heightCm() == null) {
            missingProfile.add("height");
        }
        List<String> missing = equation.measurementInputs().stream()
                .filter(key -> readings.getOrDefault(key, List.of()).isEmpty())
                .toList();
        boolean underAge = false;
        if (profile.dateOfBirth() != null
                && equation.ages() != null
                && equation.ages().min() != null) {
            underAge = Period.between(profile.dateOfBirth(), today).getYears()
                    < equation.ages().min();
        }
        boolean noDay = points.isEmpty() && missing.isEmpty() && missingProfile.isEmpty() && !underAge;
        return new Needs(missingProfile, missing, noDay, underAge);
    }

    private static Point point(
            Equation equation,
            BodyProfile profile,
            Map<String, Double> coefficients,
            Map<String, TreeMap<LocalDate, Reading>> byDay,
            TreeMap<LocalDate, Reading> weighIns,
            int weightDays,
            LocalDate day) {
        List<Caution> cautions = new ArrayList<>();
        Integer age = profile.dateOfBirth() == null
                ? null
                : Period.between(profile.dateOfBirth(), day).getYears();
        if (age != null && equation.ages() != null) {
            if (equation.ages().min() != null && age < equation.ages().min()) {
                // Too young for the equation: no estimate at all (FR-MEAS-06).
                return null;
            }
            if (!equation.ages().contains(age)) {
                cautions.add(Caution.OUTSIDE_AGES);
            }
        }
        Double bmi = null;
        if (equation.inputs().contains("bmi") && profile.heightCm() != null) {
            Reading weight = nearest(weighIns, day, weightDays);
            if (weight != null) {
                double metres = profile.heightCm() / 100.0;
                bmi = weight.value() / (metres * metres);
            }
        }
        if (coefficients.containsKey("bmi") && bmi == null) {
            // The equation needs BMI on this day, and there's no weigh-in close enough.
            return null;
        }
        if (bmi != null && equation.bmis() != null && !equation.bmis().contains(bmi)) {
            cautions.add(Caution.OUTSIDE_BMIS);
        }
        List<Term> terms = new ArrayList<>();
        if (equation.form() == Form.RATIO) {
            double top = value(equation.inputs().get(0), byDay, profile, age, bmi, day);
            double bottom = value(equation.inputs().get(1), byDay, profile, age, bmi, day);
            if (bottom <= 0) {
                return null;
            }
            for (String input : equation.inputs()) {
                terms.add(new Term(
                        input, null, value(input, byDay, profile, age, bmi, day), measuredOn(input, byDay, day), null));
            }
            return new Point(day, top / bottom, null, null, terms, 0, cautions);
        }
        double total = coefficients.getOrDefault(EstimateCatalog.CONSTANT, 0.0);
        for (String input : equation.inputs()) {
            Double coefficient = coefficients.get(input);
            if (coefficient == null) {
                continue;
            }
            double value = value(input, byDay, profile, age, bmi, day);
            double contribution = coefficient * value;
            total += contribution;
            terms.add(new Term(input, coefficient, value, measuredOn(input, byDay, day), contribution));
        }
        double band = equation.errorBand().get(profile.sex());
        if (total < 0) {
            cautions.add(Caution.BELOW_ZERO);
        }
        double shown = Math.max(0, total);
        return new Point(
                day,
                shown,
                Math.max(0, total - band),
                Math.max(0, total + band),
                terms,
                coefficients.getOrDefault(EstimateCatalog.CONSTANT, 0.0),
                cautions);
    }

    private static double value(
            String input,
            Map<String, TreeMap<LocalDate, Reading>> byDay,
            BodyProfile profile,
            Integer age,
            Double bmi,
            LocalDate day) {
        return switch (input) {
            case "age" -> age.doubleValue();
            case "height" -> profile.heightCm().doubleValue();
            case "bmi" -> bmi.doubleValue();
            default -> byDay.get(input).get(day).value();
        };
    }

    private static LocalDate measuredOn(String input, Map<String, TreeMap<LocalDate, Reading>> byDay, LocalDate day) {
        return EstimateCatalog.PROFILE_INPUTS.contains(input)
                ? null
                : byDay.get(input).get(day).date();
    }

    /** The weigh-in nearest the day within the limit; on a tie, the earlier one. */
    static Reading nearest(TreeMap<LocalDate, Reading> weighIns, LocalDate day, int limit) {
        var before = weighIns.floorEntry(day);
        var after = weighIns.ceilingEntry(day);
        long toBefore = before == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(before.getKey(), day);
        long toAfter = after == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(day, after.getKey());
        if (Math.min(toBefore, toAfter) > limit) {
            return null;
        }
        return toBefore <= toAfter ? before.getValue() : after.getValue();
    }

    /** The coefficients for the person's sex; null when a linear equation can't pick them. */
    private static Map<String, Double> coefficients(Equation equation, BodyProfile profile) {
        if (equation.form() == Form.RATIO) {
            return Map.of();
        }
        return profile.sex() == null ? null : equation.coefficients().get(profile.sex());
    }

    private static boolean needsAge(Equation equation, Map<String, Double> coefficients) {
        // Age decides whether there's an estimate at all when the equation has a minimum age.
        return equation.inputs().contains("age")
                || (coefficients != null && coefficients.containsKey("age"))
                || (equation.ages() != null && equation.ages().min() != null);
    }

    private static boolean hasProfile(Equation equation, BodyProfile profile, Map<String, Double> coefficients) {
        if (needsAge(equation, coefficients) && profile.dateOfBirth() == null) {
            return false;
        }
        return !(equation.inputs().contains("height") && profile.heightCm() == null)
                && !(coefficients.containsKey("bmi") && profile.heightCm() == null);
    }
}
