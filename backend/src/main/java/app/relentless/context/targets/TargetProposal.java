package app.relentless.context.targets;

import app.relentless.context.ai.Schemas;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * A target put forward for a section, before the user has seen it (FR-CTX-06). Claude writes these
 * as JSON matching {@link #SCHEMA}; {@link #listFrom} reads them back, leaving out any that don't
 * hold together rather than failing the whole answer.
 *
 * @param valueHigh the upper bound of a BETWEEN target; null otherwise
 */
public record TargetProposal(
        String name,
        String metric,
        TargetComparator comparator,
        BigDecimal value,
        BigDecimal valueHigh,
        String unit,
        TargetCadence cadence,
        LocalDate validFrom,
        LocalDate validTo,
        String rationale) {

    /** The most targets taken from one answer. */
    public static final int MAX_PER_ANSWER = 8;

    private static final BigDecimal LIMIT = new BigDecimal("1000000000");

    /** One target, as Claude writes it. */
    public static final Map<String, Object> SCHEMA = Schemas.object(
            Schemas.properties(
                    "name", Schemas.string("A short label in the person's words"),
                    "metric", Schemas.string("A stable snake_case key for what is measured"),
                    "comparator", Schemas.oneOf(null, "at_least", "at_most", "equal", "between"),
                    "value", Schemas.number("The figure; the lower bound for between"),
                    "valueHigh", Schemas.number("The upper bound, for between only"),
                    "unit", Schemas.string("The unit as the person would write it"),
                    "cadence", Schemas.oneOf(null, "daily", "weekly", "by_date", "ongoing"),
                    "validFrom", Schemas.string("YYYY-MM-DD, only when the section gives it"),
                    "validTo", Schemas.string("YYYY-MM-DD, only when the section gives it"),
                    "rationale", Schemas.string("One short sentence: which part of the section it comes from")),
            "valueHigh",
            "validFrom",
            "validTo");

    /** A list of targets under {@code targets}, as Claude writes it. */
    public static final Map<String, Object> LIST_SCHEMA = Schemas.object(Schemas.properties(
            "targets", Schemas.array("The targets the section implies; empty when there are none", SCHEMA)));

    /**
     * A section's targets as {@link TargetProposer} asks for them: each may say which confirmed target
     * it would change, by the tag it was given (D78).
     */
    static final Map<String, Object> CHANGES_SCHEMA = Schemas.object(Schemas.properties(
            "targets", Schemas.array("The targets the section implies; empty when there are none", withReplaces())));

    private static Map<String, Object> withReplaces() {
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = new java.util.LinkedHashMap<>((Map<String, Object>) SCHEMA.get("properties"));
        properties.put(
                "replaces",
                Schemas.string("The tag of the confirmed target this changes, such as T1; only for a change"));
        return Schemas.object(properties, "valueHigh", "validFrom", "validTo", "replaces");
    }

    /** A proposal and the tag of the confirmed target it would change, or null for a new one. */
    record Tagged(TargetProposal proposal, String replaces) {}

    /** Like {@link #listFrom}, keeping each one's {@code replaces} tag. */
    static List<Tagged> taggedFrom(JsonNode array) {
        List<Tagged> found = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return found;
        }
        for (JsonNode node : array) {
            if (found.size() >= MAX_PER_ANSWER) {
                break;
            }
            from(node).ifPresent(p -> {
                String tag = text(node, "replaces");
                found.add(new Tagged(p, tag.isEmpty() ? null : tag));
            });
        }
        return found;
    }

    /** The usable targets in a JSON array, at most {@link #MAX_PER_ANSWER}. */
    public static List<TargetProposal> listFrom(JsonNode array) {
        List<TargetProposal> proposals = new ArrayList<>();
        if (array == null || !array.isArray()) {
            return proposals;
        }
        for (JsonNode node : array) {
            if (proposals.size() >= MAX_PER_ANSWER) {
                break;
            }
            from(node).ifPresent(proposals::add);
        }
        return proposals;
    }

    static Optional<TargetProposal> from(JsonNode node) {
        if (node == null || !node.isObject()) {
            return Optional.empty();
        }
        String name = text(node, "name");
        String metric = metricKey(text(node, "metric"));
        TargetComparator comparator = constant(TargetComparator.class, text(node, "comparator"));
        TargetCadence cadence = constant(TargetCadence.class, text(node, "cadence"));
        BigDecimal value = number(node, "value");
        if (name.isEmpty() || metric == null || comparator == null || cadence == null || value == null) {
            return Optional.empty();
        }
        BigDecimal high = comparator == TargetComparator.BETWEEN ? number(node, "valueHigh") : null;
        if (comparator == TargetComparator.BETWEEN && (high == null || high.compareTo(value) < 0)) {
            return Optional.empty();
        }
        LocalDate from = date(node, "validFrom");
        LocalDate to = date(node, "validTo");
        if (from != null && to != null && from.isAfter(to)) {
            from = null;
        }
        return Optional.of(new TargetProposal(
                cut(name, TargetsApi.MAX_NAME),
                metric,
                comparator,
                value,
                high,
                cut(text(node, "unit"), TargetsApi.MAX_UNIT),
                cadence,
                from,
                to,
                cut(text(node, "rationale"), TargetsApi.MAX_RATIONALE)));
    }

    /** A metric key made to fit {@link TargetsApi#METRIC_PATTERN}, or null if nothing usable is left. */
    static String metricKey(String raw) {
        String key = raw.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_.]+", "_")
                .replaceAll("^[^a-z]+", "")
                .replaceAll("_+$", "");
        if (key.length() > 60) {
            key = key.substring(0, 60);
        }
        return key.isEmpty() ? null : key;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || !value.isString() ? "" : value.stringValue().strip();
    }

    private static BigDecimal number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber()) {
            return null;
        }
        BigDecimal number = value.decimalValue();
        return number.abs().compareTo(LIMIT) < 0 ? number : null;
    }

    private static LocalDate date(JsonNode node, String field) {
        String value = text(node, field);
        if (value.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
