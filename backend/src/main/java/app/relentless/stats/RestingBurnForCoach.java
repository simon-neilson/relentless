package app.relentless.stats;

import app.relentless.stats.ExplainApi.BmrDay;
import app.relentless.stats.ExplainApi.BmrDayKind;
import app.relentless.stats.ExplainApi.BmrEquation;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.InputDay;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resting burn's sheet as the coach reads it (FR-TRD-10, FR-TRD-11): the lines and numbers the person
 * has in front of them, in the order they read them and under the sheet's own words, rounded as the
 * sheet rounds them. Nothing of the engine's that the sheet doesn't show is here, so the coach can
 * only say what the sheet says. Anything with nothing in it is left out.
 */
public final class RestingBurnForCoach {

    private RestingBurnForCoach() {}

    /** The sheet for {@code e}, which must be resting burn's ({@link Explanation#bmr} not null). */
    public static Map<String, Object> sheet(Explanation e) {
        BmrWorking b = e.bmr();
        Map<String, Object> sheet = new LinkedHashMap<>();
        sheet.put("date", e.date().toString());
        sheet.put("headline", headline(e, b));
        put(sheet, "restingBurn", whole(e.value()));
        put(sheet, "howSure", b.flag() == null ? b.confidenceLabel() : null);
        put(sheet, "giveOrTake", whole(b.plusMinus()));
        put(sheet, "flag", b.flag());
        put(sheet, "whatItIs", b.about());
        put(sheet, "why", b.why());
        put(sheet, "next", b.next());
        put(sheet, "notes", b.notes());
        put(sheet, "equation", equation(b.equation()));
        put(sheet, "days", days(e, b));
        put(sheet, "weighIns", weighIns(b));
        put(sheet, "howItMoved", moved(b));
        put(sheet, "giveOrTakeMeans", b.giveOrTakeNote());
        put(sheet, "startsFrom", startsFrom(b));
        put(sheet, "fullWorking", fullWorking(e, b));
        put(sheet, "last4Weeks", history(b));
        put(sheet, "lookingBackOtherDays", lookBack(b));
        return sheet;
    }

    /** The top of the sheet in one line, as the person reads it. */
    static String headline(Explanation e, BmrWorking b) {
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
        return figure + " · " + b.confidenceLabel()
                + (b.plusMinus() == null ? "" : " · give or take " + Fmt.kcal(b.plusMinus()));
    }

    /** The one equation with the person's numbers in it, kcal a day. */
    private static Map<String, Object> equation(BmrEquation equation) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reads", "eaten − (resting + active) = weight change, kcal a day");
        put(out, "heading", equation.heading());
        if (equation.known()) {
            put(out, "eaten", whole(equation.eaten()));
            put(out, "resting", whole(equation.resting()));
            put(out, "restingIs", equation.resting() == null ? null : equation.restingLabel());
            put(out, "active", whole(equation.active()));
            put(out, "weightChange", whole(equation.weightChange()));
        }
        put(out, "caption", equation.caption());
        put(out, "weightLine", equation.weightLine());
        return out;
    }

    /** The days the weight change is read over, and each day the sheet lists. */
    private static Map<String, Object> days(Explanation e, BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        put(out, "title", b.daysTitle());
        put(out, "notes", b.dayNotes());
        Map<LocalDate, BmrDayKind> kinds = new HashMap<>();
        for (BmrDay day : b.days()) {
            kinds.put(day.date(), day.kind());
        }
        List<Map<String, Object>> each = new ArrayList<>();
        Map<String, Object> run = null;
        for (InputDay day : e.inputs()) {
            String is = kind(kinds.get(day.date()), day);
            boolean empty = day.intake() == null && day.active() == null && day.weighIn() == null;
            if (empty && run != null && is.equals(run.get("is"))) {
                // A run of days with nothing on them is one row, not a row each.
                run.put("to", day.date().toString());
                run.put("days", (int) run.get("days") + 1);
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            if (empty) {
                row.put("from", day.date().toString());
                row.put("to", day.date().toString());
                row.put("days", 1);
            } else {
                row.put("date", day.date().toString());
                put(row, "eaten", whole(day.intake()));
                put(row, "active", whole(day.active()));
                put(row, "weighIn", day.weighIn() == null ? null : StatsApi.round(day.weighIn(), 2));
            }
            row.put("is", is);
            each.add(row);
            run = empty ? row : null;
        }
        put(out, "each", each);
        return out;
    }

    /** What a day counted as, in the sheet's words. */
    private static String kind(BmrDayKind kind, InputDay day) {
        if (kind == null) {
            // A day the weight change isn't read over: say what it is all the same.
            if (day.counted()) {
                return "logged";
            }
            return switch (day.status()) {
                case RECONSTRUCTED -> "filled in later, not counted";
                case OPEN -> "still open";
                case UNLOGGED -> "not logged";
                case CLOSED ->
                    day.intake() == null ? "no food logged" : "logged, outside the days the weight change is read over";
            };
        }
        return switch (kind) {
            case LOGGED -> "logged";
            case FILLED_LATER -> "filled in later, not counted";
            case NOT_LOGGED -> "not logged";
            case LEFT_OUT -> "left out";
            case OPEN -> "still open";
        };
    }

    private static Map<String, Object> weighIns(BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        put(out, "readFrom", points(b.weighIns()));
        put(out, "notUsed", points(b.weighInsApart()));
        put(out, "leftOut", points(b.weighInsLeftOut()));
        put(out, "toCheck", b.weighInToCheck() == null ? null : point(b.weighInToCheck()));
        List<Map<String, Object>> lines = new ArrayList<>();
        b.segments().forEach(segment -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("from", segment.from().toString());
            line.put("to", segment.to().toString());
            line.put("startKg", StatsApi.round(segment.start(), 2));
            line.put("endKg", StatsApi.round(segment.end(), 2));
            lines.add(line);
        });
        put(out, "lineThroughThem", lines);
        put(out, "note", b.weighInsNote());
        return out;
    }

    private static List<Map<String, Object>> points(List<BmrWeighIn> weighIns) {
        return weighIns.stream().map(RestingBurnForCoach::point).toList();
    }

    private static Map<String, Object> point(BmrWeighIn weighIn) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", weighIn.date().toString());
        out.put("kg", StatsApi.round(weighIn.kg(), 2));
        return out;
    }

    /** The figure the day before, what the days say on their own, and the figure now. */
    private static Map<String, Object> moved(BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        b.scale().forEach(row -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("label", row.label());
            line.put("kcal", whole(row.value()));
            put(line, "giveOrTake", whole(row.plusMinus()));
            rows.add(line);
        });
        put(out, "rows", rows);
        put(out, "note", b.movedNote());
        return out;
    }

    /**
     * What the figure starts from, before a person's own weigh-ins and logged days have moved it, under
     * the name the sheet gives it, so the coach never calls one number by two names.
     */
    private static Map<String, Object> startsFrom(BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (b.prior() == null) {
            return out;
        }
        out.put("kcal", whole(b.prior()));
        out.put(
                "is",
                b.priorFromProfile()
                        ? "the usual figure for your height, weight, age and sex"
                        : "the starting figure you set");
        if (b.bandLow() != null && b.bandHigh() != null) {
            out.put("expectedFrom", toTen(b.bandLow()));
            out.put("expectedTo", toTen(b.bandHigh()));
        }
        return out;
    }

    /** What's behind "See the full working": the other notes, the formula, its lines and every number. */
    private static Map<String, Object> fullWorking(Explanation e, BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        put(
                out,
                "notes",
                e.notes().stream()
                        .filter(note ->
                                !b.notes().contains(note) && !b.dayNotes().contains(note))
                        .toList());
        if (!e.formula().isEmpty()) {
            out.put("formula", e.formula());
            put(out, "lines", e.worked().lines().toList());
        }
        List<Map<String, Object>> numbers = new ArrayList<>();
        e.steps().forEach(step -> {
            if (step.value() == null) {
                return;
            }
            Map<String, Object> number = new LinkedHashMap<>();
            number.put("label", step.label());
            number.put("value", StatsApi.round(step.value(), 3));
            put(number, "unit", step.unit());
            numbers.add(number);
        });
        put(out, "numbers", numbers);
        return out;
    }

    private static Map<String, Object> history(BmrWorking b) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (b.historyTitle() == null) {
            return out;
        }
        out.put("title", b.historyTitle());
        put(out, "note", b.historyNote());
        List<Map<String, Object>> days = new ArrayList<>();
        b.history().forEach(day -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", day.date().toString());
            row.put("restingBurn", whole(day.estimate()));
            put(row, "giveOrTake", whole(day.plusMinus()));
            days.add(row);
        });
        put(out, "days", days);
        return out;
    }

    /** The same day worked out looking back other numbers of days. */
    private static List<Map<String, Object>> lookBack(BmrWorking b) {
        List<Map<String, Object>> out = new ArrayList<>();
        b.lookBack().forEach(row -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("days", row.days());
            line.put("yours", row.yours());
            put(line, "theseDaysSay", whole(row.sum()));
            put(line, "theirGiveOrTake", whole(row.sumPlusMinus()));
            put(line, "restingBurn", whole(row.estimate()));
            put(line, "giveOrTake", whole(row.plusMinus()));
            put(line, "howSure", row.confidenceLabel());
            out.add(line);
        });
        return out;
    }

    /** Leaves out what has nothing in it, so the coach isn't handed a blank to explain. */
    private static void put(Map<String, Object> out, String name, Object value) {
        if (value == null
                || (value instanceof Collection<?> collection && collection.isEmpty())
                || (value instanceof Map<?, ?> map && map.isEmpty())) {
            return;
        }
        out.put(name, value);
    }

    /** Whole kcal, rounded as the sheet's sentences round it. */
    private static Long whole(Double value) {
        return value == null
                ? null
                : Long.valueOf(BigDecimal.valueOf(StatsApi.round(value, 2))
                        .setScale(0, RoundingMode.HALF_UP)
                        .longValue());
    }

    private static long toTen(double value) {
        return Math.round(value / 10) * 10;
    }
}
