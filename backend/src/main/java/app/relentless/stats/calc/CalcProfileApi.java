package app.relentless.stats.calc;

import app.relentless.settings.SettingsApi;
import app.relentless.stats.StatsApi;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Bodies for {@code /api/v1/calc-profiles} (FR-ENG-01, FR-ENG-02, FR-ENG-04). */
public final class CalcProfileApi {

    private CalcProfileApi() {}

    /**
     * A parameter set.
     *
     * @param id null for the defaults, which aren't stored
     * @param params every engine setting's value, keyed by setting
     * @param active whether it's the set in effect now
     */
    public record Profile(
            @Schema(nullable = true) UUID id,
            String hash,
            String label,
            Map<String, Object> params,
            @Schema(nullable = true) Instant createdAt,
            @Schema(nullable = true) Instant lastUsedAt,
            boolean active) {}

    /**
     * Everything the Advanced → Calculations screen needs.
     *
     * @param settings each engine setting with its description, range and default (FR-ENG-01)
     * @param current the set in effect now
     * @param defaults the published defaults
     * @param history every set the user has had in effect, most recently used first
     */
    public record ProfilesResponse(
            List<SettingsApi.SettingValue> settings, Profile current, Profile defaults, List<Profile> history) {}

    /**
     * Change engine settings and record the new set.
     *
     * @param changes settings to change; null resets one to its default
     */
    public record SaveRequest(
            @NotNull Map<String, Object> changes,
            @Size(max = 80) String label) {}

    /**
     * Preview changes before saving (FR-ENG-02).
     *
     * @param changes settings to try, over the ones in effect; null tries the default
     * @param window the period to draw, as for {@code /trends/body-energy}
     */
    public record PreviewRequest(@NotNull Map<String, Object> changes, String window) {}

    /**
     * The body and energy chart worked out twice, side by side.
     *
     * @param current with the settings in effect
     * @param proposed with the changes applied
     */
    public record PreviewResponse(StatsApi.ChartResponse current, StatsApi.ChartResponse proposed) {}
}
