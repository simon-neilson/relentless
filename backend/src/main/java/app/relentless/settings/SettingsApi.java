package app.relentless.settings;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** SettingsResponse bodies for {@code /api/v1/settings}. */
public final class SettingsApi {

    private SettingsApi() {}

    /**
     * @param version the version of the defaults file
     * @param settings every setting, in the order of the defaults file
     */
    public record SettingsResponse(int version, List<SettingValue> settings) {}

    /**
     * {@code value} and {@code defaultValue} have no type in the spec, so they may already be any JSON
     * value, null included.
     *
     * @param overridden whether the user has changed it from the default
     */
    public record SettingValue(
            String key,
            SettingType type,

            @Schema(description = "The value in effect: the user's, or the default")
            Object value,

            @Schema(description = "The default from settings/defaults.yml")
            Object defaultValue,

            boolean overridden,
            @Schema(nullable = true) BigDecimal min,
            @Schema(nullable = true) BigDecimal max,
            List<String> choices,
            boolean nullable,
            String description) {}
}
