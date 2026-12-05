package app.relentless.settings;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * One setting from {@code settings/defaults.yml}: its type, default and allowed values.
 *
 * @param nullable whether the setting may be unset (null), such as {@code bmr.startKcal}
 * @param title its plain name, as a person reads it (FR-SET-08)
 * @param category where it's listed (FR-SET-10)
 * @param level everyday, or one of the engine's own parameters; advanced when left out
 * @param also other words people use for it, for search
 * @param clients the clients it means something on; both when left out
 * @param home the anchor of a client screen's own control for it, or null when it's listed under
 *     More on its category's page (FR-SET-09)
 */
public record SettingDefinition(
        String key,
        SettingType type,
        @JsonProperty("default") JsonNode defaultValue,
        BigDecimal min,
        BigDecimal max,
        List<String> choices,
        boolean nullable,
        String description,
        String title,
        SettingCategory category,
        SettingLevel level,
        List<String> also,
        List<SettingClient> clients,
        String home) {

    public SettingDefinition {
        choices = choices == null ? List.of() : List.copyOf(choices);
        level = level == null ? SettingLevel.ADVANCED : level;
        also = also == null ? List.of() : List.copyOf(also);
        clients = clients == null || clients.isEmpty() ? List.of(SettingClient.values()) : List.copyOf(clients);
    }

    /** Why the value isn't allowed for this setting, or empty if it is. */
    public Optional<String> problemWith(JsonNode value) {
        if (value == null || value.isNull()) {
            return nullable ? Optional.empty() : Optional.of("can't be empty");
        }
        return switch (type) {
            case INTEGER ->
                value.isIntegralNumber() ? checkRange(value.decimalValue()) : Optional.of("must be a whole number");
            case DECIMAL -> value.isNumber() ? checkRange(value.decimalValue()) : Optional.of("must be a number");
            case BOOLEAN -> value.isBoolean() ? Optional.empty() : Optional.of("must be true or false");
            case CHOICE ->
                value.isString() && choices.contains(value.stringValue())
                        ? Optional.empty()
                        : Optional.of("must be one of " + choices);
            case NUMBERS -> numbers(value);
            case STEPS -> steps(value);
        };
    }

    /** The most items a list setting holds. */
    static final int MAX_ITEMS = 20;

    private Optional<String> numbers(JsonNode value) {
        if (!value.isArray() || value.size() > MAX_ITEMS) {
            return Optional.of("must be a list of at most " + MAX_ITEMS + " numbers");
        }
        for (JsonNode item : value) {
            if (!item.isNumber()) {
                return Optional.of("must be a list of numbers");
            }
            Optional<String> problem = checkRange(item.decimalValue());
            if (problem.isPresent()) {
                return Optional.of("each " + problem.get());
            }
        }
        return Optional.empty();
    }

    private Optional<String> steps(JsonNode value) {
        if (!value.isArray() || value.size() > MAX_ITEMS) {
            return Optional.of("must be a list of at most " + MAX_ITEMS + " steps");
        }
        for (JsonNode step : value) {
            JsonNode percent = step.get("percent");
            JsonNode reps = step.get("reps");
            if (!step.isObject()
                    || step.size() != 2
                    || percent == null
                    || !percent.isNumber()
                    || reps == null
                    || !reps.isIntegralNumber()) {
                return Optional.of("must be steps of a percent and whole reps");
            }
            Optional<String> problem = checkRange(percent.decimalValue());
            if (problem.isPresent()) {
                return Optional.of("each percent " + problem.get());
            }
            if (reps.intValue() < 1 || reps.intValue() > 100) {
                return Optional.of("each step's reps must be 1 to 100");
            }
        }
        return Optional.empty();
    }

    private Optional<String> checkRange(BigDecimal number) {
        if (min != null && number.compareTo(min) < 0) {
            return Optional.of("must be at least " + min.toPlainString());
        }
        if (max != null && number.compareTo(max) > 0) {
            return Optional.of("must be at most " + max.toPlainString());
        }
        return Optional.empty();
    }
}
