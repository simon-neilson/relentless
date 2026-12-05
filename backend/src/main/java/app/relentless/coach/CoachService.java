package app.relentless.coach;

import app.relentless.ai.MedicalAlert;
import app.relentless.ai.RedFlags;
import app.relentless.coach.agent.AgentListener;
import app.relentless.coach.agent.AgentRequest;
import app.relentless.coach.agent.AgentResult;
import app.relentless.coach.agent.CoachAgent;
import app.relentless.coach.agent.CoachAiException;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.coach.output.ReportMarkup;
import app.relentless.coach.prompt.CoachInstructions;
import app.relentless.coach.prompt.PromptAssembler;
import app.relentless.coach.prompt.TimeFacts;
import app.relentless.coach.tools.CoachToolbox;
import app.relentless.coach.usage.BudgetService;
import app.relentless.goals.TodayLayouts;
import app.relentless.settings.UserDay;
import app.relentless.user.ProfileResponse;
import app.relentless.user.ProfileService;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaSystemMessageParam;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Writes coaching outputs (SPEC §4.9): the briefing, reviews, answers and post-log reactions.
 *
 * <p>A job runs in two steps. {@link #start} checks consent and the budget and records the output as
 * being written, quickly, so the caller can refuse at once. {@link #run} then assembles the prompt,
 * runs the coach, checks what it wrote and stores it. Every figure must cite a tool result
 * (FR-COACH-06): for a report, the coach is sent back once to fix any that don't; answers and
 * reactions to logs aren't, so they're written by one call and never replaced. What's still uncited
 * is kept for the app to mark. A required chart is added if the coach left it out (FR-COACH-04), and a
 * warning sign in what the user wrote always gets an alert (FR-COACH-08).
 */
@Service
public class CoachService {

    /** A "generating" row this much older than its task's timeout belongs to a run that died. */
    private static final Duration STALE_GRACE = Duration.ofMinutes(2);

    private final CoachTasks tasks;
    private final CoachGuard guard;
    private final BudgetService budget;
    private final CoachOutputStore store;
    private final PromptAssembler prompts;
    private final CoachInstructions instructions;
    private final CoachToolbox toolbox;
    private final CoachAgent agent;
    private final RedFlags redFlags;
    private final ProfileService profiles;
    private final TodayLayouts layouts;
    private final UserDay days;
    private final Clock clock;

    CoachService(
            CoachTasks tasks,
            CoachGuard guard,
            BudgetService budget,
            CoachOutputStore store,
            PromptAssembler prompts,
            CoachInstructions instructions,
            CoachToolbox toolbox,
            CoachAgent agent,
            RedFlags redFlags,
            ProfileService profiles,
            TodayLayouts layouts,
            UserDay days,
            Clock clock) {
        this.tasks = tasks;
        this.guard = guard;
        this.budget = budget;
        this.store = store;
        this.prompts = prompts;
        this.instructions = instructions;
        this.toolbox = toolbox;
        this.agent = agent;
        this.redFlags = redFlags;
        this.profiles = profiles;
        this.layouts = layouts;
        this.days = days;
        this.clock = clock;
    }

    /** The first day of the last full week, by the user's week start (FR-COACH-04). */
    public LocalDate lastWeekStart(UUID userId) {
        ProfileResponse profile = profiles.get(userId);
        return today(userId)
                .with(java.time.temporal.TemporalAdjusters.previousOrSame(profile.weekStart()))
                .minusWeeks(1);
    }

    /** Today as the person counts it (SPEC §5.1): just after midnight, it's still yesterday. */
    public LocalDate today(UUID userId) {
        return days.today(userId);
    }

    /**
     * Checks the job may run and records its output as being written.
     *
     * @return the new output's id
     * @throws CoachGuard.AiConsentNeededException 403, without consent to AI processing
     * @throws BudgetService.BudgetPausedException 429, once the month's budget is used up
     * @throws CoachOutputStore.AlreadyGeneratingException 409, while the same output is being written
     */
    public UUID start(UUID userId, CoachJob job) {
        guard.requireAiConsent(userId);
        budget.requireAvailable(userId);
        CoachTaskSettings settings = tasks.get(job.task());
        return store.start(
                userId,
                job.task(),
                job.periodStart(),
                job.periodEnd(),
                job.subjectId(),
                job.userText(),
                instructions.version(),
                settings.timeout().plus(STALE_GRACE));
    }

    /**
     * Writes the output {@link #start} recorded. Takes as long as the coach does; call it off the
     * request thread.
     *
     * @throws CoachAiException if the coach couldn't finish; the output is then marked failed
     */
    public CoachApi.CoachOutput run(UUID userId, UUID outputId, CoachJob job, AgentListener listener) {
        try {
            return write(userId, outputId, job, listener);
        } catch (CoachAiException e) {
            store.fail(userId, outputId, e.failure().name());
            throw e;
        } catch (RuntimeException e) {
            store.fail(userId, outputId, "FAILED");
            throw e;
        }
    }

    /** Whether food is part of how the person uses the app, so coaching follows it (FR-COACH-10). */
    String foodNote(UUID userId) {
        return layouts.foodInUseFor(userId)
                ? "Food logging: in use. The user logs food or has a goal on energy or a macro, so intake,"
                        + " the balance and the smoothed deficit belong in your coaching."
                : "Food logging: not in use. The user hasn't logged food lately and has no goal on energy or a"
                        + " macro. Leave out intake, how complete the log was, macros, the balance, the"
                        + " smoothed deficit and resting burn unless they ask, and never read a day with no"
                        + " food logged as a day of eating nothing.";
    }

    private CoachApi.CoachOutput write(UUID userId, UUID outputId, CoachJob job, AgentListener listener) {
        CoachTaskSettings settings = tasks.get(job.task());
        ProfileResponse profile = profiles.get(userId);
        ZoneId zone = zone(profile);
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));
        LocalDate today = today(userId);
        PromptAssembler.SystemPrompt system = prompts.build(userId, settings, today);

        List<RedFlags.Sign> signs = redFlags.scan(job.userText());
        TimeFacts time = new TimeFacts(now, job.periodStart(), job.periodEnd(), profile.weekStart(), List.of())
                .withNote(foodNote(userId));
        if (!signs.isEmpty()) {
            time = time.withNote("What the user wrote mentions possible warning signs ("
                    + RedFlags.names(signs)
                    + "). Raise a medical alert and lead with a clear prompt to seek care.");
        }

        List<BetaMessageParam> messages = new ArrayList<>(earlierConversation(userId, job));
        messages.add(BetaMessageParam.ofUser(job.userMessage()));
        messages.add(BetaMessageParam.ofSystem(
                BetaSystemMessageParam.builder().content(time.message()).build()));

        AgentResult result = agent.run(
                new AgentRequest(
                        userId,
                        settings,
                        system.system(),
                        toolbox.forTask(settings),
                        messages,
                        today,
                        zone,
                        outputId,
                        (text, refs) ->
                                ReportMarkup.citationProblems(text, refs::contains, system.contextTypes()::contains)),
                listener);

        // Only a Preview button the run's own tool checked is kept (FR-TRD-11).
        String body = ReportMarkup.keepPreviews(result.text(), result.notes().previews());
        if (settings.requiredChart() != null) {
            CoachTaskSettings.RequiredChart chart = settings.requiredChart();
            body = ReportMarkup.ensureChart(
                    body, chart.kind(), job.periodEnd().minusDays(chart.days() - 1L), job.periodEnd());
        }
        List<MedicalAlert> alerts = new ArrayList<>(result.notes().alerts());
        if (alerts.isEmpty()) {
            redFlags.alert(signs).ifPresent(alerts::add);
        }
        return store.complete(
                userId,
                outputId,
                new CoachOutputStore.Finished(
                        body,
                        result.refs().cited(ReportMarkup.citedStats(body)),
                        alerts,
                        result.notes().proposals(),
                        ReportMarkup.uncitedFigures(body),
                        transcriptJson(result.transcript()),
                        result.model()));
    }

    /** The conversation an earlier output came from, exactly as it was (SPEC §6.5). */
    private List<BetaMessageParam> earlierConversation(UUID userId, CoachJob job) {
        if (job.followUpOf() == null) {
            return List.of();
        }
        return store.transcript(userId, job.followUpOf())
                .map(CoachService::parseTranscript)
                .orElse(List.of());
    }

    static String transcriptJson(List<BetaMessageParam> transcript) {
        try {
            return ObjectMappers.jsonMapper().writeValueAsString(transcript);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Can't store the conversation", e);
        }
    }

    static List<BetaMessageParam> parseTranscript(String json) {
        try {
            return ObjectMappers.jsonMapper().readValue(json, new TypeReference<List<BetaMessageParam>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Can't read the stored conversation", e);
        }
    }

    private static ZoneId zone(ProfileResponse profile) {
        return ZoneId.of(profile.timezone());
    }
}
