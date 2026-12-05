package app.relentless.stats.source;

import app.relentless.engine.ProvenanceMix;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A day's figures as the text {@link DaySummaries} seals: JSON arrays by position, which keeps each
 * day's row small. Numbers come back exactly as they went in.
 *
 * <p>{@code [day, basis, entryCount, nutrition, intakeMix, loggedActiveKcal, deviceActiveKcal,
 * activityMix, steps, watchKcalInLogged, activeOverridden, burnSteps, movement]}, where the day is its
 * epoch day, nutrition is {@code [kcal, protein, carbs, fat, sugar, fibre, alcohol, meals]} (meals
 * as bits: breakfast 1, lunch 2, dinner 4), a mix is {@code [precise, estimated, reconstructed]},
 * movement is {@code [distanceKm, floors, deviceWorkoutsKcal, loggedWorkoutsKcal, sessions,
 * sessionsKcal]} and sessions are {@code [activeMinutes, {typeKey: tally}]} with each tally's
 * figures in the order {@link Sessions.Tally} declares them. A change to any of this, or to what a
 * {@link DayContent} holds, changes {@link DaySummaries#VERSION}.
 */
final class DaySummaryCodec {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private DaySummaryCodec() {}

    static String write(LocalDate date, String basis, DayContent c) {
        ArrayNode a = JSON.createArrayNode();
        a.add(date.toEpochDay());
        a.add(basis);
        a.add(c.entryCount());
        a.add(nutrition(c.nutrition()));
        a.add(mix(c.intakeMix()));
        number(a, c.loggedActiveKcal());
        number(a, c.deviceActiveKcal());
        a.add(mix(c.activityMix()));
        number(a, c.steps());
        put(a, c.watchKcalInLogged());
        a.add(c.activeOverridden());
        number(a, c.burnSteps());
        a.add(movement(c.movement()));
        return JSON.writeValueAsString(a);
    }

    /**
     * The figures a text holds, if it was written for this day under this basis; empty when it's for
     * another day, another basis, or can't be read, so the day is summed again.
     */
    static Optional<DayContent> read(String text, LocalDate date, String basis) {
        try {
            // path() rather than get(): a missing part reads as missing, which can't be read as a figure.
            JsonNode a = JSON.readTree(text);
            if (!a.isArray() || a.size() != 13 || a.path(0).longValue() != date.toEpochDay()) {
                return Optional.empty();
            }
            if (!basis.equals(a.path(1).stringValue())) {
                return Optional.empty();
            }
            return Optional.of(new DayContent(
                    a.path(2).intValue(),
                    nutrition(a.path(3)),
                    mix(a.path(4)),
                    number(a.path(5)),
                    number(a.path(6)),
                    mix(a.path(7)),
                    number(a.path(8)),
                    a.path(9).doubleValue(),
                    a.path(10).booleanValue(),
                    number(a.path(11)),
                    movement(a.path(12))));
        } catch (JacksonException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static JsonNode nutrition(NutritionTotals n) {
        if (n == null) {
            return JSON.nullNode();
        }
        ArrayNode a = JSON.createArrayNode();
        number(a, n.kcal());
        number(a, n.proteinG());
        number(a, n.carbsG());
        number(a, n.fatG());
        number(a, n.sugarG());
        number(a, n.fibreG());
        number(a, n.alcoholStd());
        NutritionTotals.Meals m = n.meals();
        a.add((m.breakfast() ? 1 : 0) | (m.lunch() ? 2 : 0) | (m.dinner() ? 4 : 0));
        return a;
    }

    private static NutritionTotals nutrition(JsonNode a) {
        if (a.isNull()) {
            return null;
        }
        int meals = a.path(7).intValue();
        return new NutritionTotals(
                number(a.path(0)),
                number(a.path(1)),
                number(a.path(2)),
                number(a.path(3)),
                number(a.path(4)),
                number(a.path(5)),
                number(a.path(6)),
                new NutritionTotals.Meals((meals & 1) != 0, (meals & 2) != 0, (meals & 4) != 0));
    }

    private static JsonNode mix(ProvenanceMix m) {
        ArrayNode a = JSON.createArrayNode();
        put(a, m.precise());
        put(a, m.estimated());
        put(a, m.reconstructed());
        return a;
    }

    private static ProvenanceMix mix(JsonNode a) {
        return new ProvenanceMix(
                a.path(0).doubleValue(), a.path(1).doubleValue(), a.path(2).doubleValue());
    }

    private static JsonNode movement(Movement m) {
        ArrayNode a = JSON.createArrayNode();
        number(a, m.distanceKm());
        number(a, m.floors());
        number(a, m.deviceWorkoutsKcal());
        number(a, m.loggedWorkoutsKcal());
        a.add(sessions(m.sessions()));
        number(a, m.sessionsKcal());
        return a;
    }

    private static Movement movement(JsonNode a) {
        return new Movement(
                number(a.path(0)),
                number(a.path(1)),
                number(a.path(2)),
                number(a.path(3)),
                sessions(a.path(4)),
                number(a.path(5)));
    }

    private static JsonNode sessions(Sessions s) {
        if (s == null) {
            return JSON.nullNode();
        }
        ArrayNode a = JSON.createArrayNode();
        put(a, s.activeMinutes());
        ObjectNode byType = JSON.createObjectNode();
        // Sorted, so the same day always reads the same.
        new TreeMap<>(s.byType()).forEach((key, t) -> byType.set(key, tally(t)));
        a.add(byType);
        return a;
    }

    private static Sessions sessions(JsonNode a) {
        if (a.isNull()) {
            return null;
        }
        Map<String, Sessions.Tally> byType = new TreeMap<>();
        for (Map.Entry<String, JsonNode> e : a.path(1).properties()) {
            byType.put(e.getKey(), tally(e.getValue()));
        }
        return new Sessions(a.path(0).doubleValue(), byType);
    }

    private static JsonNode tally(Sessions.Tally t) {
        ArrayNode a = JSON.createArrayNode();
        a.add(t.count());
        put(a, t.minutes());
        put(a, t.km());
        number(a, t.longestKm());
        number(a, t.shortestKm());
        number(a, t.longestMinutes());
        number(a, t.shortestMinutes());
        number(a, t.lastKm());
        number(a, t.lastMinutes());
        put(a, t.pairedKm());
        put(a, t.pairedMinutes());
        return a;
    }

    private static Sessions.Tally tally(JsonNode a) {
        return new Sessions.Tally(
                a.path(0).intValue(),
                a.path(1).doubleValue(),
                a.path(2).doubleValue(),
                number(a.path(3)),
                number(a.path(4)),
                number(a.path(5)),
                number(a.path(6)),
                number(a.path(7)),
                number(a.path(8)),
                a.path(9).doubleValue(),
                a.path(10).doubleValue());
    }

    private static void number(ArrayNode a, Double value) {
        if (value == null) {
            a.addNull();
        } else {
            put(a, value);
        }
    }

    /** A whole number without its ".0", which reads back as the same double. */
    private static void put(ArrayNode a, double value) {
        boolean whole = value == Math.rint(value) && Math.abs(value) < 1e15;
        boolean negativeZero = value == 0 && Double.doubleToRawLongBits(value) != 0;
        if (whole && !negativeZero) {
            a.add((long) value);
        } else {
            a.add(value);
        }
    }

    private static Double number(JsonNode node) {
        return node.isNull() ? null : node.doubleValue();
    }
}
