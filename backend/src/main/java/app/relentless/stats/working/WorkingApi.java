package app.relentless.stats.working;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Bodies for {@code /api/v1/stats/working} (FR-TRD-10). */
public final class WorkingApi {

    private WorkingApi() {}

    /** How the coach's suggestions for a figure stand. */
    public enum SuggestionsStatus {
        /** Written, and still right for the figure's data and settings. */
        READY,
        /** AI processing isn't agreed to, or the task is turned off. */
        OFF,
        /** The month's AI budget is used up. */
        PAUSED,
        /** The coach couldn't write them this time; opening the card again tries again. */
        FAILED
    }

    /**
     * The coach's suggestions for one figure.
     *
     * @param suggestions up to three, most useful first, without the ones put off with Not now
     * @param notes causes in the data rather than a setting, with no button
     * @param settingsLookRight said when there's nothing to suggest
     * @param writtenAt when they were written; null unless ready
     */
    public record WorkingSuggestions(
            String figure,
            LocalDate date,
            SuggestionsStatus status,
            List<WorkingSuggestion> suggestions,
            List<String> notes,
            @Schema(nullable = true) String settingsLookRight,
            @Schema(nullable = true) Instant writtenAt) {}

    /**
     * One setting change the coach suggests. Never applied by itself: Preview opens the settings
     * preview with it filled in (FR-ENG-02).
     *
     * @param key the setting
     * @param name the setting in plain words
     * @param value the suggested value, inside the setting's range
     * @param current the setting's value now
     * @param reason why, in a sentence or two
     * @param figureNow the figure on its day now
     * @param figureWith the figure on its day with the change, worked out by the engine
     */
    public record WorkingSuggestion(
            String key,
            String name,
            Object value,
            Object current,
            String reason,
            @Schema(nullable = true) Double figureNow,
            @Schema(nullable = true) Double figureWith) {}

    /**
     * A question about one figure on a Show the working sheet (FR-TRD-11).
     *
     * @param date the day the sheet shows; today when null
     * @param followUpOf an earlier answer about the same figure, to carry on that conversation
     */
    public record WorkingQuestionRequest(
            @NotBlank @Size(max = 80) String figure,
            @Schema(nullable = true) LocalDate date,
            @NotBlank @Size(max = 2000) String question,
            @Schema(nullable = true) java.util.UUID followUpOf) {}

    /** Not now: hides a suggestion until the figure's data or settings change. */
    public record DismissSuggestionRequest(
            @NotBlank @Size(max = 80) String figure,
            @NotBlank @Size(max = 80) String key,
            Object value) {}
}
