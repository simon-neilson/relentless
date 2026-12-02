package app.relentless.stats.calc;

import app.relentless.settings.SettingsApi;
import app.relentless.stats.ExplainApi;
import app.relentless.stats.StatsApi;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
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
    public record PreviewRequest(
            @NotNull Map<String, Object> changes,
            String window,

            @Schema(nullable = true, description = "A figure from Show the working, such as bmr.estimate, to preview")
            String figure,

            @Schema(nullable = true, description = "The figure's day; today when null")
            LocalDate date) {

        public PreviewRequest(Map<String, Object> changes, String window) {
            this(changes, window, null, null);
        }
    }

    /**
     * The body and energy chart worked out twice, side by side.
     *
     * @param current with the settings in effect
     * @param proposed with the changes applied
     * @param figure the figure asked for, worked out both ways; null when none was asked for
     */
    public record PreviewResponse(
            StatsApi.ChartResponse current,
            StatsApi.ChartResponse proposed,
            @Schema(nullable = true) FigurePreview figure) {}

    /**
     * One Show the working figure with the settings in effect and with the changes (FR-ENG-02).
     *
     * @param now the figure on its day with the settings in effect
     * @param proposed the figure on its day with the changes
     * @param workingNow the figure's working with the settings in effect
     * @param workingProposed the figure's working with the changes
     * @param days the figure on each day of the window, both ways
     * @param moves what the change does over the window: {@code average}, {@code swing} (the mean
     *     change from one day to the next), {@code flagged} (days that can't be trusted),
     *     {@code balance} (the average daily balance) and {@code onBudget} (days that met the
     *     target deficit)
     */
    public record FigurePreview(
            String figure,
            LocalDate date,
            String label,
            String unit,
            @Schema(nullable = true) Double now,
            @Schema(nullable = true) Double proposed,
            ExplainApi.Explanation workingNow,
            ExplainApi.Explanation workingProposed,
            List<FigurePreviewDay> days,
            List<PreviewMove> moves) {}

    /** The figure on one day, with the settings in effect and with the changes. */
    public record FigurePreviewDay(
            LocalDate date,
            @Schema(nullable = true) Double now,
            @Schema(nullable = true) Double proposed,
            boolean flaggedNow,
            boolean flaggedProposed) {}

    /**
     * One thing the change moves, over the window.
     *
     * @param key {@code average}, {@code swing}, {@code flagged}, {@code balance} or {@code onBudget}
     * @param unit {@code kcal}, the figure's unit, or {@code days}
     */
    public record PreviewMove(
            String key,
            String unit,
            @Schema(nullable = true) Double now,
            @Schema(nullable = true) Double proposed) {}
}
