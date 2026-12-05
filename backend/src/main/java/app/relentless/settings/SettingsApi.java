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
     * @param title its plain name (FR-SET-08)
     * @param category where it's listed (FR-SET-10)
     * @param level everyday, or one of the engine's own parameters
     * @param also other words people use for it, for search
     * @param clients the clients it means something on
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
            String description,
            String title,
            SettingCategory category,
            SettingLevel level,
            List<String> also,
            List<SettingClient> clients,

            @Schema(
                    nullable = true,
                    description = "The anchor of a client screen's own control for it; null when it's"
                            + " listed under More on its category's page (FR-SET-09)")
            String home) {}
}
