package app.relentless.coach.tools;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The figures one coaching run fetched, each with its reference id (FR-COACH-06). Every result of a
 * citable tool is registered here, and the copy Claude sees carries its {@code ref}.
 */
public final class StatRefs {

    private final Map<String, StatRef> byId = new LinkedHashMap<>();

    /**
     * Registers a citable result.
     *
     * @return the result as Claude should see it: {@code ref} first, then the tool's fields
     */
    public synchronized ObjectNode register(String tool, JsonNode input, ObjectNode result) {
        String id = "s" + (byId.size() + 1);
        ObjectNode compact = result.deepCopy();
        compact.remove("series");
        byId.put(
                id,
                new StatRef(
                        id,
                        tool,
                        StatLabels.describe(tool, input),
                        input,
                        decimal(result.get("value")).orElse(null),
                        text(result.get("unit")).orElse(null),
                        date(result, "from").orElse(null),
                        date(result, "to").orElse(null),
                        result.hasNonNull("coverage") && result.get("coverage").isNumber()
                                ? result.get("coverage").doubleValue()
                                : null,
                        provenanceMix(result.get("provenanceMix")),
                        compact,
                        null,
                        null,
                        null));
        ObjectNode seen = result.objectNode();
        seen.put("ref", id);
        Iterator<Map.Entry<String, JsonNode>> fields = result.properties().iterator();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            seen.set(field.getKey(), field.getValue());
        }
        return seen;
    }

    public synchronized boolean contains(String id) {
        return byId.containsKey(id);
    }

    public synchronized List<StatRef> all() {
        return Collections.unmodifiableList(new ArrayList<>(byId.values()));
    }

    /** Only the references the text cites, in the order they were fetched. */
    public synchronized List<StatRef> cited(java.util.Collection<String> ids) {
        return byId.values().stream().filter(ref -> ids.contains(ref.id())).toList();
    }

    /** Shares of precise, estimated and reconstructed data, or null if the result has none. */
    private static Map<String, Double> provenanceMix(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        Map<String, Double> mix = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> share : node.properties()) {
            if (share.getValue().isNumber()) {
                mix.put(share.getKey(), share.getValue().doubleValue());
            }
        }
        return mix;
    }

    private static Optional<BigDecimal> decimal(JsonNode node) {
        return node != null && node.isNumber() ? Optional.of(node.decimalValue()) : Optional.empty();
    }

    private static Optional<String> text(JsonNode node) {
        return node != null && node.isString() ? Optional.of(node.stringValue()) : Optional.empty();
    }

    /** A window's day, from {@code window.from} or a top-level {@code from}. */
    private static Optional<LocalDate> date(JsonNode result, String side) {
        JsonNode window = result.get("window");
        JsonNode node = window != null && window.isObject() ? window.get(side) : result.get(side);
        if (node == null || !node.isString()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(node.stringValue()));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
