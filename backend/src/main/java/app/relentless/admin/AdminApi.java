package app.relentless.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Response shapes for the admin console (SPEC §4.22). They hold counts, tokens, durations, costs and
 * labels only (FR-ADM-02); AdminContractTest fails when a field is added that isn't on its list.
 */
public final class AdminApi {

    private AdminApi() {}

    /** Whether you hold the admin role, so the web knows to show the console's link. */
    public record AdminAccessResponse(boolean admin) {}

    /**
     * AI use across every account for a period (FR-ADM-09). The total, people and groups count calls on
     * Relentless's AI only.
     *
     * @param from the first day, in your timezone
     * @param to the last day, in your timezone
     * @param by what the groups are: function, agent, model, person or day
     * @param then what each group is split by, if anything
     * @param people how many people made AI calls in the period
     * @param costPerPersonMonthAud the period's cost per person with AI use, scaled to an average month
     * @param ownAi calls on people's own AI in the period, apart, by provider (SPEC FR-OWN-09)
     * @param demo the demo accounts' AI use in the period, apart: they're made-up people, left out of
     *     every other figure (FR-ADM-14)
     */
    public record AdminAiUsageResponse(
            LocalDate from,
            LocalDate to,
            String by,
            @Schema(nullable = true) String then,
            AdminAiFigures total,
            int people,
            BigDecimal costPerPersonMonthAud,
            List<AdminAiGroup> groups,
            List<AdminOwnAiProvider> ownAi,
            AdminAiDemoUse demo) {}

    /** The demo accounts' AI use, as one figure (FR-ACC-12, FR-ADM-14). */
    public record AdminAiDemoUse(long calls, BigDecimal costAud) {}

    /**
     * One provider's calls on people's own AI (SPEC FR-OWN-09). They cost Relentless nothing, so
     * only calls and tokens. Never a key, an address or a self-hosted model's name.
     *
     * @param key the provider's id, such as {@code openai} or {@code self-hosted}
     * @param label its name, such as "OpenAI"
     * @param people how many people made calls on it in the period
     */
    public record AdminOwnAiProvider(
            String key, String label, int people, long calls, long inputTokens, long outputTokens) {}

    /**
     * One group of AI calls.
     *
     * @param key stable within its kind: a function, agent or model id ({@code unassigned} for a call
     *     no function claims), {@code member-3}, or an ISO date
     * @param label what to show: the function's name, the agent or model, "Member 3" or "You", or the
     *     date
     * @param groups the group split by {@code then}; empty when there's no split
     */
    public record AdminAiGroup(String key, String label, AdminAiFigures figures, List<AdminAiGroup> groups) {}

    /**
     * Figures for a set of AI calls (FR-ADM-09).
     *
     * @param escalated calls retried on the task's escalation model (FR-AI-03)
     * @param refused calls that stopped on a refusal
     * @param estimatesReused known numbers reused from the library or estimate cache (FR-FOOD-09)
     */
    public record AdminAiFigures(
            long calls,
            long inputTokens,
            long outputTokens,
            long cacheReadTokens,
            long cacheWriteTokens,
            BigDecimal costAud,
            BigDecimal costPerCallAud,
            long meanLatencyMs,
            long p95LatencyMs,
            long escalated,
            long refused,
            long estimatesReused) {}

    /**
     * The console's first view (FR-ADM-06).
     *
     * @param people every account
     * @param activeInPeriod people with an active day in the period
     * @param activeToday people active today, last 7 and 28 days: ending today, in your timezone
     * @param stickinessPercent average daily active people over people active in the period
     */
    public record AdminOverviewResponse(
            LocalDate from,
            LocalDate to,
            int people,
            int activeInPeriod,
            int activeToday,
            int active7,
            int active28,
            int stickinessPercent,
            AdminRetentionSummary retention,
            AdminAiSummary ai,
            List<AdminDay> days) {}

    /**
     * Retention at week 4 (FR-ADM-06).
     *
     * @param eligible people at least four weeks past joining
     * @param activeWeek4 of them, people active in their fourth week
     * @param goalCheckWeek4 of them, people who saw their goals' progress in their fourth week
     * @param goalCheck3Week4 of them, people who checked their goals on 3 or more days in their fourth
     *     week: the headline measure (FR-ADM-18)
     */
    public record AdminRetentionSummary(int eligible, int activeWeek4, int goalCheckWeek4, int goalCheck3Week4) {}

    /**
     * AI cost at a glance (FR-ADM-06).
     *
     * @param monthToDateAud this month so far, each person's month in their timezone
     * @param projectedMonthAud this month at the rate so far
     * @param costPerActivePersonMonthAud the period's AI cost per active person, scaled to a month
     * @param highestPersonMonthAud the most any one person has cost this month
     * @param ceilingAud the operator's ceiling on any budget (SPEC §6.8), if set
     */
    public record AdminAiSummary(
            BigDecimal monthToDateAud,
            BigDecimal projectedMonthAud,
            BigDecimal costPerActivePersonMonthAud,
            BigDecimal highestPersonMonthAud,
            @Schema(nullable = true) BigDecimal ceilingAud) {}

    /** One day of the period: active people and AI cost. */
    public record AdminDay(LocalDate day, int activePeople, BigDecimal aiCostAud) {}

    /** Every account, by label (FR-ADM-07). */
    public record AdminPeopleResponse(List<AdminPerson> people) {}

    /**
     * One account (FR-ADM-07).
     *
     * @param key {@code you} or {@code member-3}
     * @param lastActiveDay their own day, or null if never
     * @param weeksActive weeks since joining with an active day
     * @param goalChecks28 days in the last 28 they saw their goals' progress
     * @param clients the clients they used in the last 28 days: android, ios, web, other
     * @param budgetAud their monthly AI budget, capped by the ceiling (FR-SET-04)
     * @param aiPaused whether this month's AI has reached their budget
     * @param ownAi the provider of their own AI, such as "OpenAI", when one is connected (SPEC FR-OWN-09)
     */
    public record AdminPerson(
            String key,
            String label,
            LocalDate joinedOn,
            @Schema(nullable = true) LocalDate lastActiveDay,
            int activeDays7,
            int activeDays28,
            int weeksActive,
            int goalChecks28,
            List<String> clients,
            BigDecimal aiMonthAud,
            BigDecimal budgetAud,
            boolean aiPaused,
            @Schema(nullable = true) String ownAi) {}

    /** Use by function and client for a period (FR-ADM-08). */
    public record AdminEngagementResponse(
            LocalDate from, LocalDate to, List<AdminFunctionUse> functions, List<AdminClientUse> clients) {}

    /**
     * One function's use (FR-ADM-08).
     *
     * @param activeDaySharePercent of everyone's active days in the period, the share that used it
     * @param previousRequests requests in the period of the same length just before
     */
    public record AdminFunctionUse(
            String key, String label, int people, long requests, int activeDaySharePercent, long previousRequests) {}

    /** One client's use: android, ios, web or other. */
    public record AdminClientUse(String key, int people, long requests) {}

    /** Each person's weeks since joining (FR-ADM-08). */
    public record AdminRetentionResponse(List<AdminRetentionRow> rows) {}

    public record AdminRetentionRow(String key, String label, LocalDate joinedOn, List<AdminRetentionWeek> weeks) {}

    /**
     * One week since joining; week 1 starts on the day they joined.
     *
     * @param goalCheckDays days that week they checked their goals (FR-ADM-18)
     * @param fromSavedChanges the week was before use was counted, so its days come from saved
     *     changes and can't show goal checks
     */
    public record AdminRetentionWeek(
            int week, int activeDays, boolean goalCheck, int goalCheckDays, boolean fromSavedChanges) {}

    /**
     * Problems and Something's off notes (FR-ADM-15, FR-ADM-16), newest first.
     *
     * @param notes notes sent in the period, each with the problems its sender met in the 10 minutes
     *     before
     * @param problems problems last seen in the period, at most 500
     */
    public record AdminProblemsResponse(
            LocalDate from, LocalDate to, List<AdminNote> notes, List<AdminProblem> problems) {}

    /**
     * One problem: the same kind, client, screen and detail from one person on one day (FR-ADM-15).
     * Stripped of numbers, quoted text, emails and ids before it was kept.
     *
     * @param key {@code you}, {@code member-3} or {@code demo}
     * @param label "You", "Member 3" or "Demo"
     * @param kind crash, request, shown, log_failed, log_retry, stuck or server
     * @param client android, ios, web, other or server
     * @param screen the screen's route, or the function for a server problem
     * @param detail a failed request's method, route and status, then the error's type and message
     * @param stack code locations
     * @param count how many times that day
     * @param actionable whether the person who met it may have it fixed without the owner's yes: an
     *     admin or someone given that permission, never a demo account (FR-ADM-19)
     */
    public record AdminProblem(
            String key,
            String label,
            LocalDate day,
            String kind,
            String client,
            String build,
            String screen,
            String detail,
            String stack,
            int count,
            Instant firstAt,
            Instant lastAt,
            boolean actionable) {}

    /**
     * A Something's off note (FR-ADM-16): the only words the console shows, which the person chose to
     * send to the owner.
     *
     * @param words what happened, in their words; empty when they wrote nothing
     * @param problems the problems they met in the 10 minutes before
     * @param screenshotRef asks {@code /api/v1/admin/problems/screenshots/{ref}} for the screenshot
     *     sent with it; none when they took it out, or once it's been erased after 30 days
     * @param actionable whether the person who sent it may have it fixed without the owner's yes
     *     (FR-ADM-19)
     */
    public record AdminNote(
            String key,
            String label,
            Instant at,
            String client,
            String build,
            String screen,
            String words,
            List<AdminProblem> problems,
            @Schema(nullable = true) @Nullable String screenshotRef,
            boolean actionable) {}

    /**
     * The first-run funnel (FR-ADM-17): of the people who joined in the period, how many reached each
     * step and how long it took.
     *
     * @param people people who joined in the period
     * @param steps the funnel, in order
     * @param rows one per person who joined in the period, newest first
     */
    public record AdminFirstRunResponse(
            LocalDate from, LocalDate to, int people, List<AdminFirstRunStep> steps, List<AdminFirstRunRow> rows) {}

    /**
     * One step of the first run.
     *
     * @param key consent, device, goal_set, goal_seen, logged or returned
     * @param reached people who've done it
     * @param of people it's counted over: those who joined after the step began to be recorded
     * @param medianMinutes the median time from joining to doing it, of those who did; null if none
     */
    public record AdminFirstRunStep(
            String key,
            String label,
            int reached,
            int of,
            @Schema(nullable = true) Long medianMinutes) {}

    /**
     * One person's first run, in minutes from joining; null where they haven't yet.
     *
     * @param beforeRecording joined before device data and goal checks began to be recorded, so those
     *     two are unknown rather than not done
     * @param returnedDays days from joining to their next active day
     */
    public record AdminFirstRunRow(
            String key,
            String label,
            LocalDate joinedOn,
            boolean beforeRecording,
            @Schema(nullable = true) Long consentMinutes,
            @Schema(nullable = true) Long deviceMinutes,
            @Schema(nullable = true) Long goalSetMinutes,
            @Schema(nullable = true) Long goalSeenMinutes,
            @Schema(nullable = true) Long loggedMinutes,
            @Schema(nullable = true) Integer returnedDays) {}
}
