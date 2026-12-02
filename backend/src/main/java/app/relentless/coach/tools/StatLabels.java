package app.relentless.coach.tools;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** A short, plain description of what a tool was asked for, such as "weight.trend · delta · last 7 days". */
final class StatLabels {

    private StatLabels() {}

    static String describe(String tool, JsonNode input) {
        List<String> parts = new ArrayList<>();
        addText(parts, input, "metric");
        addText(parts, input, "aggregation");
        JsonNode window = input == null ? null : input.get("window");
        if (window != null && window.isObject()) {
            parts.add(window(window));
        } else if (window != null && window.isString() && !window.stringValue().isBlank()) {
            parts.add(spec(window.stringValue()));
        }
        for (String key : List.of("figure", "date", "template", "exercise", "id")) {
            addText(parts, input, key);
        }
        return parts.isEmpty() ? tool : String.join(" · ", parts);
    }

    private static String window(JsonNode window) {
        String kind = text(window, "kind");
        return switch (kind == null ? "" : kind) {
            case "lastDays" ->
                "last " + text(window, "days") + " days"
                        + (window.hasNonNull("endingOn") ? " to " + text(window, "endingOn") : "");
            case "range" -> text(window, "from") + " to " + text(window, "to");
            case "calendarWeek" -> "week of " + text(window, "date");
            case "calendarMonth" -> "month of " + text(window, "date");
            case "since" -> "since " + text(window, "from");
            case "allTime" -> "all time";
            default -> "window";
        };
    }

    /** One of the engine's window specs (M6), such as {@code last:30} or {@code range:2026-01-01..2026-02-14}. */
    static String spec(String spec) {
        int colon = spec.indexOf(':');
        String kind = colon < 0 ? spec : spec.substring(0, colon);
        String rest = colon < 0 ? "" : spec.substring(colon + 1);
        return switch (kind) {
            case "last" -> {
                int at = rest.indexOf('@');
                yield at < 0
                        ? "last " + rest + " days"
                        : "last " + rest.substring(0, at) + " days to " + rest.substring(at + 1);
            }
            case "range" -> rest.replace("..", " to ");
            case "week" -> rest.isEmpty() ? "this week" : "week of " + rest;
            case "month" -> rest.isEmpty() ? "this month" : "month " + rest;
            case "since" -> "since " + rest;
            case "all" -> "all time";
            default -> spec;
        };
    }

    private static void addText(List<String> parts, JsonNode input, String key) {
        String value = text(input, key);
        if (value != null && !value.isBlank()) {
            parts.add(value);
        }
    }

    private static String text(JsonNode node, String key) {
        if (node == null || !node.hasNonNull(key)) {
            return null;
        }
        JsonNode value = node.get(key);
        return value.isValueNode() ? value.asString() : null;
    }
}
