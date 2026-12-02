package app.relentless.sessions;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** Your session categories and types, and the figures each has (FR-TRN-39, SPEC §5.5). */
public final class SessionCategoriesApi {

    private SessionCategoriesApi() {}

    /**
     * @param categories each with its types, archived ones included
     * @param olderMetrics older metric names kept for the same figures, such as a goal saved before
     *     categories existed
     * @param attendanceMetric the metric attendance shows by default (FR-TRN-29)
     */
    public record SessionCategoriesResponse(
            List<SessionCategoryView> categories,
            List<SessionMetricAlias> olderMetrics,
            @Schema(nullable = true) String attendanceMetric) {}

    /**
     * @param key never changes; it names the category's metrics
     * @param burnsEnergy whether its sessions add to the day's burn (FR-TRN-41)
     * @param exercise whether their minutes are active minutes and their burn a workout's
     * @param coachBrief how the coach treats its sessions
     * @param clinicianPlans whether a new plan in it is taken to be a clinician's (FR-TRN-43)
     * @param metrics its count, minutes and days
     */
    public record SessionCategoryView(
            @Schema(nullable = true) UUID id,
            String key,
            String name,
            String icon,
            String description,
            boolean burnsEnergy,
            boolean exercise,
            String coachBrief,
            List<SessionCategoryPrompt> prompts,
            boolean clinicianPlans,
            boolean archived,
            List<SessionMetricView> metrics,
            List<SessionTypeView> types) {}

    /**
     * @param icon its own icon, or its category's
     * @param aliases the other words for it, typed or sent by a hub
     * @param setRecords what a set of an exercise new to the type records (FR-TRN-40)
     * @param burnsEnergy its own setting, or its category's
     * @param exercise its own setting, or its category's
     * @param prompts its own prompts, or its category's
     * @param metrics its count, minutes, days and named totals
     */
    public record SessionTypeView(
            @Schema(nullable = true) UUID id,
            String key,
            String name,
            String icon,
            List<String> aliases,
            List<String> setRecords,
            List<SessionTypeTotal> totals,
            @Schema(nullable = true) String headlineTotal,
            String better,
            boolean burnsEnergy,
            boolean exercise,
            List<SessionCategoryPrompt> prompts,
            boolean archived,
            List<SessionMetricView> metrics) {}

    /**
     * A named total.
     *
     * @param from what it's worked out from: MINUTES or DISTANCE
     * @param per for a rate, what it's divided by
     * @param report SUM, LATEST, BEST or RATE
     * @param better for the best, which way is best
     */
    public record SessionTypeTotal(
            String key,
            String name,
            String unit,
            String from,
            @Schema(nullable = true) String per,
            String report,
            String better) {}

    public record SessionCategoryPrompt(String text, int everyMinutes) {}

    /**
     * A session metric, for stats, Trends, goals and Today.
     *
     * @param metric such as {@code sessions.<category>.count} or {@code sessions.<category>.<type>.days}
     * @param additive whether its days sum
     */
    public record SessionMetricView(String metric, String label, String unit, boolean additive) {}

    /** An older metric name and the session metric it means. */
    public record SessionMetricAlias(String metric, String means, String label, String unit) {}
}
