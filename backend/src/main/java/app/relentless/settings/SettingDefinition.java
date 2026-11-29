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
 */
public record SettingDefinition(
        String key,
        SettingType type,
        @JsonProperty("default") JsonNode defaultValue,
        BigDecimal min,
        BigDecimal max,
        List<String> choices,
        boolean nullable,
        String description) {

    public SettingDefinition {
        choices = choices == null ? List.of() : List.copyOf(choices);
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
        };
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
