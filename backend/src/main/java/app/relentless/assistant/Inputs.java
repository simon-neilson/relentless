package app.relentless.assistant;

import app.relentless.common.web.Problems;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Reads tool inputs. Strict tool use gives every field, nullable ones as null; bad values become a
 * 400 problem that goes back to Claude as an error it can correct.
 */
final class Inputs {

    private Inputs() {}

    static String text(JsonNode in, String field) {
        JsonNode v = in.path(field);
        return v.isString() && !v.asString().isBlank() ? v.asString().strip() : null;
    }

    static String requiredText(JsonNode in, String field) {
        String value = text(in, field);
        if (value == null) {
            throw Problems.badRequest(field + " is required.");
        }
        return value;
    }

    static BigDecimal number(JsonNode in, String field) {
        JsonNode v = in.path(field);
        if (v.isNull() || v.isMissingNode()) {
            return null;
        }
        if (!v.isNumber()) {
            throw Problems.badRequest(field + " must be a number.");
        }
        return v.decimalValue();
    }

    static Integer integer(JsonNode in, String field) {
        BigDecimal n = number(in, field);
        return n == null ? null : n.intValue();
    }

    static LocalDate date(JsonNode in, String field) {
        String value = text(in, field);
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw Problems.badRequest(field + " must be a date as YYYY-MM-DD.");
        }
    }

    static LocalTime time(JsonNode in, String field) {
        String value = text(in, field);
        try {
            return value == null
                    ? null
                    : LocalTime.parse(value.length() == 5 ? value : value.substring(0, Math.min(8, value.length())));
        } catch (DateTimeParseException e) {
            throw Problems.badRequest(field + " must be a time as HH:MM.");
        }
    }

    static UUID id(JsonNode in, String field) {
        String value = text(in, field);
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest(field + " must be an id from a tool result.");
        }
    }

    static List<String> strings(JsonNode in, String field) {
        List<String> out = new ArrayList<>();
        in.path(field).valueStream().filter(JsonNode::isString).limit(10).forEach(v -> out.add(v.asString()));
        return out;
    }

    static <E extends Enum<E>> E enumValue(JsonNode in, String field, Class<E> type) {
        String value = text(in, field);
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest(
                    field + " must be one of " + java.util.Arrays.toString(type.getEnumConstants()) + ".");
        }
    }

    static List<JsonNode> items(JsonNode in, String field, int max) {
        List<JsonNode> out = new ArrayList<>();
        in.path(field).valueStream().forEach(out::add);
        if (out.isEmpty()) {
            throw Problems.badRequest(field + " needs at least one item.");
        }
        if (out.size() > max) {
            throw Problems.badRequest(field + " holds at most " + max + " items; split it up.");
        }
        return out;
    }

    static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    static <T> T required(T value) {
        if (value == null) {
            throw Problems.badRequest("A required field is missing.");
        }
        return value;
    }
}
