package app.relentless.sessions;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Your session categories and types, and the figures each has (FR-TRN-39, SPEC §5.5). */
public final class SessionCategoriesApi {

    private SessionCategoriesApi() {}

    /**
     * @param categories each with its types, archived ones included
     * @param olderMetrics older metric names kept for the same figures, such as a goal saved before
     *     categories existed
     * @param attendanceMetric the metric attendance shows by default (FR-TRN-29)
     * @param setupNeeds the parts of the app, such as money, that setup's What do you do? offers to
     *     turn on (FR-TRN-46, D81)
     */
    public record SessionCategoriesResponse(
            List<SessionCategoryView> categories,
            List<SessionMetricAlias> olderMetrics,
            @Schema(nullable = true) String attendanceMetric,
            @Schema(nullable = true) @Nullable List<String> setupNeeds) {}

    /**
     * @param key never changes; it names the category's metrics
     * @param burnsEnergy whether its sessions add to the day's burn (FR-TRN-41)
     * @param exercise whether their minutes are active minutes and their burn a workout's
     * @param coachBrief how the coach treats its sessions
     * @param clinicianPlans whether a new plan in it is taken to be a clinician's (FR-TRN-43)
     * @param panel a screen its page shows above its sessions, such as money (FR-MON-13); none if
     *     null
     * @param metrics its count, minutes and days
     * @param setup whether setup's What do you do? offers it (FR-TRN-46, D81); null for a category of
     *     the person's own, which it always shows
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
            @Schema(nullable = true) @Nullable String panel,
            boolean archived,
            List<SessionMetricView> metrics,
            List<SessionTypeView> types,
            @Schema(nullable = true) @Nullable Boolean setup) {}

    /**
     * @param icon its own icon, or its category's
     * @param aliases the other words for it, typed or sent by a hub
     * @param setRecords what a set of an exercise new to the type records (FR-TRN-40)
     * @param burnsEnergy its own setting, or its category's
     * @param exercise its own setting, or its category's
     * @param prompts its own prompts, or its category's
     * @param ownSwitches whether it sets burning energy and counting as exercise itself, rather than
     *     following its category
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
            boolean ownSwitches,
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

    /** A line shown while a session runs, every so many minutes (FR-NOT-05). */
    public record SessionPromptInput(
            @NotBlank @Size(max = 200) String text,
            @NotNull @Min(5) @Max(240) Integer everyMinutes) {}

    /**
     * A session metric, for stats, Trends, goals and Today.
     *
     * @param metric such as {@code sessions.<category>.count} or {@code sessions.<category>.<type>.days}
     * @param additive whether its days sum
     */
    public record SessionMetricView(String metric, String label, String unit, boolean additive) {}

    /** An older metric name and the session metric it means. */
    public record SessionMetricAlias(String metric, String means, String label, String unit) {}

    /**
     * A new category of your own (FR-TRN-39). Its key is made from its name and never changes.
     *
     * @param coachBrief how the coach treats its sessions, in a sentence or two
     * @param prompts lines shown while one of its sessions runs (FR-NOT-05); none if left out
     */
    public record SessionCategoryInput(
            @NotBlank @Size(max = 60) String name,
            @Size(max = 40) String icon,
            @Size(max = 500) String description,
            @NotNull Boolean burnsEnergy,
            @NotNull Boolean exercise,
            @Size(max = 1000) String coachBrief,
            Boolean clinicianPlans,
            @Size(max = 6) List<@Valid SessionPromptInput> prompts) {}

    /**
     * Changes the fields that are present. An archived category keeps its history.
     *
     * @param prompts replaces its prompts; an empty list removes them
     */
    public record UpdateSessionCategoryRequest(
            @Size(min = 1, max = 60) String name,
            @Size(max = 40) String icon,
            @Size(max = 500) String description,
            Boolean burnsEnergy,
            Boolean exercise,
            @Size(max = 1000) String coachBrief,
            Boolean clinicianPlans,
            Boolean archived,
            @Size(max = 6) List<@Valid SessionPromptInput> prompts) {}

    /**
     * A new session type of your own, in a category (FR-TRN-39).
     *
     * @param aliases other words for it, typed in Log or sent by a hub; none may be another type's
     * @param setRecords what a set of an exercise new to it records (FR-TRN-40); weight and reps if
     *     left out
     * @param headlineTotal the key of the total its sessions are compared on, or none
     * @param better MORE, LESS or NEITHER; NEITHER if left out
     * @param burnsEnergy its own setting, or left out to follow the category
     * @param exercise its own setting, or left out to follow the category
     * @param prompts its own prompts, or left out to follow the category
     */
    public record SessionTypeInput(
            @NotBlank @Size(max = 60) String name,
            @Size(max = 40) String icon,
            @Size(max = 30) List<@NotBlank @Size(max = 40) String> aliases,
            @Size(max = 7) List<@NotBlank String> setRecords,
            @Size(max = 10) List<@Valid SessionTypeTotalInput> totals,
            @Size(max = 40) String headlineTotal,
            String better,
            Boolean burnsEnergy,
            Boolean exercise,
            @Size(max = 6) List<@Valid SessionPromptInput> prompts) {}

    /**
     * Changes the fields that are present.
     *
     * @param categoryId moves it to another of your categories
     * @param followCategory true clears its own energy and exercise settings and prompts, so it
     *     follows its category again
     * @param prompts its own prompts, replacing any; an empty list means none, whatever its category
     *     has
     */
    public record UpdateSessionTypeRequest(
            @Size(min = 1, max = 60) String name,
            @Size(max = 40) String icon,
            UUID categoryId,
            @Size(max = 30) List<@NotBlank @Size(max = 40) String> aliases,
            @Size(max = 7) List<@NotBlank String> setRecords,
            @Size(max = 10) List<@Valid SessionTypeTotalInput> totals,
            @Size(max = 40) String headlineTotal,
            String better,
            Boolean burnsEnergy,
            Boolean exercise,
            Boolean followCategory,
            Boolean archived,
            @Size(max = 6) List<@Valid SessionPromptInput> prompts) {}

    /**
     * A named total.
     *
     * @param key made from its name when left out
     * @param from MINUTES or DISTANCE
     * @param per for a RATE, what it's divided by
     * @param report SUM, LATEST, BEST or RATE
     * @param better for the BEST, which way is best; MORE if left out
     */
    public record SessionTypeTotalInput(
            @Size(max = 40) String key,
            @NotBlank @Size(max = 40) String name,
            @NotBlank @Size(max = 20) String unit,
            @NotBlank String from,
            String per,
            @NotBlank String report,
            String better) {}

    /**
     * A session someone said they did, logged with the proposed type when it's accepted.
     *
     * @param time local time, if they said
     */
    public record ProposedSession(
            @NotNull LocalDate date,
            @Schema(nullable = true) LocalTime time,
            @NotNull @Min(1) @Max(1440) Integer minutes,
            @Schema(nullable = true) BigDecimal distanceKm) {}

    /**
     * A figure a page you shared shows (FR-SRC-04), such as a progress count: saved as one of the
     * type's totals on the day it was read, never as a session.
     *
     * @param key the key of the type's total
     * @param name for a total the type doesn't have yet, its name; it's added when you accept
     * @param unit for a new total, its unit
     * @param report for a new total, how it's reported over a week: LATEST, BEST or SUM
     * @param date the day it was read
     */
    public record ProposedTotal(
            @NotBlank @Size(max = 40) String key,
            @Schema(nullable = true) String name,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) String report,
            @NotNull BigDecimal value,
            @NotNull LocalDate date) {}

    /**
     * A category or type the coach or Log proposed. Nothing is saved until you accept it.
     *
     * @param kind CATEGORY, TYPE, or PAGE: sessions read from a page you shared (FR-SRC-06)
     * @param category the new category: the proposal itself, or the one a new type goes in
     * @param categoryKey for a type in a category you already have, that category
     * @param type the new type, for a TYPE
     * @param session a session you said you did, logged with the type when you accept
     * @param typeId for a PAGE, the type of yours its sessions are
     * @param sessions for a PAGE, the sessions it shows, each with its day and length
     * @param totals for a PAGE, the figures it shows that aren't sessions (FR-SRC-04)
     * @param status PENDING, ACCEPTED or REJECTED
     * @param source COACH or ASSISTANT
     */
    public record SessionProposalView(
            UUID id,
            String kind,
            @Schema(nullable = true) SessionCategoryInput category,
            @Schema(nullable = true) String categoryKey,
            @Schema(nullable = true) SessionTypeInput type,
            @Schema(nullable = true) ProposedSession session,
            @Schema(nullable = true) UUID typeId,
            @Schema(nullable = true) List<ProposedSession> sessions,
            @Schema(nullable = true) List<ProposedTotal> totals,
            String reason,
            String status,
            String source,
            Instant createdAt,
            @Schema(nullable = true) Instant decidedAt) {}

    public record SessionProposalsResponse(List<SessionProposalView> proposals) {}

    /**
     * Your categories in the menu, in order (FR-TRN-46). The first keeps a button when there are
     * three or more.
     *
     * @param arranged whether you've arranged it; until then it follows the categories you've had a
     *     session in over the last 90 days
     * @param mainTypeId your main type: the first category's main type, or none
     */
    public record SessionMenuView(
            List<SessionMenuItem> categories,
            boolean arranged,
            @Schema(nullable = true) UUID mainTypeId) {}

    /**
     * One category in the menu.
     *
     * @param mainTypeId the type a new session in it starts as; none when it has no live type
     */
    public record SessionMenuItem(
            UUID categoryId,
            String key,
            String name,
            String icon,
            @Schema(nullable = true) UUID mainTypeId,
            @Schema(nullable = true) String mainTypeName) {}

    /**
     * The whole menu, in order: setup, Settings → Menu, or More's "Put in the menu". A category left
     * out is taken out of the menu and doesn't join it again by itself.
     */
    public record ArrangeSessionMenuRequest(
            @NotNull @Size(max = 40) List<@Valid SessionMenuEntry> categories) {}

    /**
     * @param mainTypeId one of the category's live types, or null to leave it as it is
     */
    public record SessionMenuEntry(
            @NotNull UUID categoryId,
            @Schema(nullable = true) UUID mainTypeId) {}
}
