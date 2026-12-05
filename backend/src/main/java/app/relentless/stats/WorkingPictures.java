package app.relentless.stats;

import app.relentless.engine.DayResult;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Reading;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.FigurePicture;
import app.relentless.stats.ExplainApi.HistoryDay;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.ExplainApi.Term;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each figure's working as pictures (FR-TRD-06), for every figure but resting burn: its equation as
 * terms, and its last four weeks with the days logged and the days it can't be trusted. Read from the
 * explanation's own steps and parts, so the picture and the words always agree.
 */
final class WorkingPictures {

    /** The last four weeks, the day itself included. */
    static final int HISTORY_DAYS = 28;

    /** Meals shown as their own terms; the rest are added up as one. */
    private static final int MAX_MEALS = 4;

    private WorkingPictures() {}

    /** The picture for an explanation, or null for a figure that has none. */
    static FigurePicture of(Metrics metrics, Snapshot snapshot, Explanation e) {
        if (e.bmr() != null || e.figure() == null) {
            return null;
        }
        LocalDate day = e.date();
        return switch (e.figure()) {
            case "energy.balance" -> balance(metrics, snapshot, e, day);
            case "energy.active" -> active(metrics, snapshot, e, day);
            case "energy.intake" -> intake(metrics, snapshot, e, day);
            case "energy.balanceSmoothed" -> smoothed(metrics, snapshot, e, day);
            default -> Metrics.isTrend(e.figure()) ? trend(metrics, snapshot, e, day) : null;
        };
    }

    private static FigurePicture balance(Metrics metrics, Snapshot snapshot, Explanation e, LocalDate day) {
        if (e.value() == null) {
            return null;
        }
        Double eaten = step(e, "intake");
        Double resting = step(e, "B");
        Double active = step(e, "active");
        boolean soFar = snapshot.status(day) == app.relentless.engine.DayStatus.OPEN;
        List<Term> terms = List.of(
                new Term("eaten", eaten, "kcal", "eaten", null),
                new Term(soFar ? "resting burn so far" : "resting burn", resting, "kcal", "resting", "−"),
                new Term("active burn", active, "kcal", "active", "−"));
        Term result = new Term(e.value() <= 0 ? "deficit" : "surplus", Math.abs(e.value()), "kcal", "balance", null);
        DayResult today = snapshot.timeline().on(day);
        String untrusted = untrustedBmr(today)
                ? "Resting burn is outside its expected range, so this balance can't be trusted either."
                : null;
        return new FigurePicture(
                terms,
                result,
                untrusted,
                energyHistory(metrics, snapshot, "energy.balance", day, true),
                logged(snapshot, day));
    }

    private static FigurePicture active(Metrics metrics, Snapshot snapshot, Explanation e, LocalDate day) {
        if (e.value() == null) {
            return null;
        }
        EnergyParts.Categories c = snapshot.categories(day);
        List<Term> terms = c == null
                ? List.of(new Term("active burn", e.value(), "kcal", "active", null))
                : List.of(
                        new Term("steps", round(c.steps()), "kcal", "steps", null),
                        new Term("workouts", round(c.workouts()), "kcal", "workouts", "+"),
                        new Term("other activities", round(c.other()), "kcal", "other", "+"));
        return new FigurePicture(
                terms,
                new Term("active burn", e.value(), "kcal", "active", null),
                null,
                energyHistory(metrics, snapshot, "activity.activeKcal", day, false),
                logged(snapshot, day));
    }

    private static FigurePicture intake(Metrics metrics, Snapshot snapshot, Explanation e, LocalDate day) {
        if (e.value() == null) {
            return null;
        }
        List<BreakdownPart> meals = e.parts().stream()
                .filter(p -> p.level() == 0 && p.value() != null)
                .toList();
        List<Term> terms = new ArrayList<>();
        double rest = 0;
        for (int i = 0; i < meals.size(); i++) {
            BreakdownPart meal = meals.get(i);
            if (i < MAX_MEALS - 1 || meals.size() == MAX_MEALS) {
                terms.add(new Term(
                        meal.label().toLowerCase(java.util.Locale.ROOT),
                        meal.value(),
                        "kcal",
                        "meal",
                        terms.isEmpty() ? null : "+"));
            } else {
                rest += meal.value();
            }
        }
        if (rest > 0) {
            terms.add(new Term("other meals", round(rest), "kcal", "meal", terms.isEmpty() ? null : "+"));
        }
        if (terms.isEmpty()) {
            terms.add(new Term("eaten", e.value(), "kcal", "meal", null));
        }
        return new FigurePicture(
                terms,
                new Term("eaten", e.value(), "kcal", "eaten", null),
                null,
                energyHistory(metrics, snapshot, "intake.kcal", day, false),
                logged(snapshot, day));
    }

    private static FigurePicture smoothed(Metrics metrics, Snapshot snapshot, Explanation e, LocalDate day) {
        if (e.value() == null || e.daysUsed() == 0) {
            return null;
        }
        double sum = e.inputs().stream()
                .filter(i -> i.counted() && i.value() != null)
                .mapToDouble(ExplainApi.InputDay::value)
                .sum();
        List<Term> terms = List.of(
                new Term(e.daysUsed() + " days' balances added up", round(sum), "kcal", "balance", null),
                new Term("days", (double) e.daysUsed(), null, "count", "÷"));
        Term result = new Term(
                e.value() <= 0 ? "deficit a day" : "surplus a day", Math.abs(e.value()), "kcal", "balance", null);
        boolean anyUntrusted = false;
        for (ExplainApi.InputDay i : e.inputs()) {
            anyUntrusted |= i.counted() && untrustedBmr(snapshot.timeline().on(i.date()));
        }
        String untrusted = anyUntrusted
                ? "Resting burn couldn't be trusted on some of these days, so neither can their balances."
                : null;
        return new FigurePicture(
                terms,
                result,
                untrusted,
                energyHistory(metrics, snapshot, "energy.balanceSmoothed", day, true),
                logged(snapshot, day));
    }

    private static FigurePicture trend(Metrics metrics, Snapshot snapshot, Explanation e, LocalDate day) {
        if (e.value() == null) {
            return null;
        }
        EngineParams p = snapshot.params();
        String unit = e.unit();
        String key = Metrics.measurementKey(e.figure()).orElseThrow();
        Set<LocalDate> weighed = new HashSet<>();
        for (Reading reading : snapshot.readings(key)) {
            weighed.add(reading.date());
        }
        List<Term> terms;
        if (p.trendMethod().equals("ewma")) {
            Double yesterday = step(e, "T(yesterday)");
            Double reading = step(e, "W");
            if (yesterday == null) {
                boolean earlier = weighed.stream().anyMatch(d -> d.isBefore(day));
                terms = List.of(new Term(
                        earlier ? "started again from recent readings" : "first reading",
                        e.value(),
                        unit,
                        "weight",
                        null));
            } else if (reading == null) {
                terms = List.of(new Term("yesterday's, held: no reading today", yesterday, unit, "weight", null));
            } else {
                double move = e.value() - yesterday;
                terms = List.of(
                        new Term("yesterday's", yesterday, unit, "weight", null),
                        new Term(
                                Fmt.percent(p.trendWeightAlpha()) + " of the way to today's " + Fmt.number(reading, 1),
                                round(Math.abs(move), 2),
                                unit,
                                "weight",
                                move < 0 ? "−" : "+"));
            }
        } else {
            terms = List.of(new Term("average of " + e.daysUsed() + " readings", e.value(), unit, "weight", null));
        }
        List<HistoryDay> history = new ArrayList<>();
        Map<LocalDate, Double> values =
                byDay(metrics.series(e.figure(), snapshot, day.minusDays(HISTORY_DAYS - 1L), day));
        int logged = 0;
        for (LocalDate d = day.minusDays(HISTORY_DAYS - 1L); !d.isAfter(day); d = d.plusDays(1)) {
            boolean had = weighed.contains(d);
            logged += had ? 1 : 0;
            history.add(new HistoryDay(d, round(values.get(d), 2), had, false));
        }
        return new FigurePicture(terms, new Term("smoothed", e.value(), unit, "weight", null), null, history, logged);
    }

    /** The figure over the last four weeks; {@code flagBmr} marks days whose resting burn can't be trusted. */
    private static List<HistoryDay> energyHistory(
            Metrics metrics, Snapshot snapshot, String metric, LocalDate day, boolean flagBmr) {
        LocalDate from = day.minusDays(HISTORY_DAYS - 1L);
        Map<LocalDate, Double> values = byDay(metrics.series(metric, snapshot, from, day));
        List<HistoryDay> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(day); d = d.plusDays(1)) {
            out.add(new HistoryDay(
                    d,
                    round(values.get(d)),
                    snapshot.status(d).isComplete(),
                    flagBmr && untrustedBmr(snapshot.timeline().on(d))));
        }
        return out;
    }

    private static int logged(Snapshot snapshot, LocalDate day) {
        int n = 0;
        for (LocalDate d = day.minusDays(HISTORY_DAYS - 1L); !d.isAfter(day); d = d.plusDays(1)) {
            n += snapshot.status(d).isComplete() ? 1 : 0;
        }
        return n;
    }

    private static boolean untrustedBmr(DayResult result) {
        return result != null && result.bmr() != null && result.bmr().lowConfidence();
    }

    private static Double step(Explanation e, String symbol) {
        for (Step s : e.steps()) {
            if (s.symbol().equals(symbol)) {
                return s.value();
            }
        }
        return null;
    }

    private static Map<LocalDate, Double> byDay(MetricSeries series) {
        Map<LocalDate, Double> out = new HashMap<>();
        for (DailyValue v : series.values()) {
            out.put(v.date(), v.value());
        }
        return out;
    }

    private static Double round(Double value) {
        return value == null ? null : (double) Math.round(value);
    }

    private static Double round(double value, int places) {
        double scale = Math.pow(10, places);
        return Math.round(value * scale) / scale;
    }

    private static Double round(Double value, int places) {
        return value == null ? null : round(value.doubleValue(), places);
    }
}
