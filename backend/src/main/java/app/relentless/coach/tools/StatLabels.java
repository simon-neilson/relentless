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
        }
        for (String key : List.of("date", "template", "exercise", "id")) {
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
