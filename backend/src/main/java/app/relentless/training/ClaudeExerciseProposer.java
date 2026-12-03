package app.relentless.training;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.common.db.RowLevelSecurity;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks Claude to propose equipment, muscles, a weight rule and a step for each exercise name
 * (FR-TRN-02). Only exercise names and session names are sent, never personal data. Any failure,
 * a refusal, a paused budget or the task being off gives no proposals, and the import falls back to
 * plain defaults.
 *
 * <p>It's part of importing a gym log, so it runs under the {@code import_map} task's settings
 * (FR-AI-01; Sonnet by default, SPEC D5), through the AI core's gateway, after the budget check
 * (FR-SET-04), with the call in the usage ledger (§6.8).
 */
@Component
class ClaudeExerciseProposer implements ExerciseProposer {

    /** The AI task an exercise import belongs to. */
    static final String TASK = "import_map";

    private static final Logger log = LoggerFactory.getLogger(ClaudeExerciseProposer.class);

    private static final String SYSTEM = """
            You set up a gym-training app's exercise library from the names in someone's own gym log.
            For each exercise name, propose:
            - equipment: MACHINE, CABLE, BARBELL, DUMBBELL, SMITH, BODYWEIGHT or OTHER
            - weightRule, how the weight they log is counted:
              AS_SHOWN (the number on the stack, bar or plates; also one-arm machines logged as shown),
              DUMBBELL_PAIR (they log one dumbbell of a pair),
              EACH_SIDE (they log one leg or arm, e.g. Bulgarian split squats),
              BODYWEIGHT_MINUS (assisted or offset bodyweight moves; they log the assist),
              BODYWEIGHT_PLUS (weighted dips or pull-ups; they log the added weight),
              BASE_PLUS (a fixed base plus what they add; give baseLoad in kg)
            - weightStep: the usual increment in kg (2.5 for plates or a Smith bar, the stack step for
              machines and cables, 2 or 2.5 for dumbbells)
            - primaryMuscles and secondaryMuscles: keys from the list given, only those keys
            Keep each name exactly as given. When a name is unclear, choose OTHER and AS_SHOWN.""";

    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    ClaudeExerciseProposer(
            AiGateway gateway,
            AiSettingsService settings,
            ObjectProvider<BudgetGuard> budget,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.gateway = gateway;
        this.settings = settings;
        this.budget = budget;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public List<Proposal> propose(UUID userId, List<Named> exercises, List<String> muscleKeys) {
        TaskSettings task = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return settings.settings(userId, TASK);
        });
        if (task == null || !task.enabled()) {
            return List.of();
        }
        try {
            budget.ifAvailable(guard -> guard.check(userId));
        } catch (ErrorResponseException e) {
            log.info("Exercise proposals skipped: AI is paused");
            return List.of();
        }
        String names = exercises.stream()
                .map(e -> "- " + e.name() + " (session: " + e.session() + ")")
                .collect(Collectors.joining("\n"));
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .system(SYSTEM)
                .addUserMessage("Muscle keys: " + String.join(", ", muscleKeys) + "\n\nExercises:\n" + names)
                .outputConfig(Proposals.class)
                .build()
                .rawParams();
        MessageCreateParams params = structured.toBuilder()
                .outputConfig(structured.outputConfig().orElseThrow().toBuilder()
                        .effort(OutputConfig.Effort.of(task.effort()))
                        .build())
                .build();
        Message reply;
        long started = System.nanoTime();
        try {
            reply = gateway.create(new AiCall(userId, task.task()), params, Duration.ofSeconds(task.timeoutSeconds()));
        } catch (AnthropicException | IllegalStateException e) {
            log.warn("Exercise proposals failed: {}", e.getClass().getSimpleName());
            return List.of();
        }
        StopReason stopped = reply.stopReason().orElse(StopReason.END_TURN);
        ledger.record(new UsageRecord(
                userId,
                TASK,
                PersonalAi.recordedModel(task.model(), reply),
                null,
                reply.usage().inputTokens(),
                reply.usage().outputTokens(),
                reply.usage().cacheReadInputTokens().orElse(0L),
                reply.usage().cacheCreationInputTokens().orElse(0L),
                (System.nanoTime() - started) / 1_000_000,
                false,
                0,
                stopped.equals(StopReason.END_TURN) ? null : stopped.asString()));
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Exercise proposals stopped early: {}", stopped.asString());
            return List.of();
        }
        String text = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        try {
            Proposals proposals = json.readValue(text, Proposals.class);
            return proposals == null || proposals.exercises() == null
                    ? List.of()
                    : proposals.exercises().stream()
                            .map(ProposedExercise::toProposal)
                            .toList();
        } catch (JacksonException e) {
            log.warn("Exercise proposals weren't the JSON asked for");
            return List.of();
        }
    }

    record Proposals(List<ProposedExercise> exercises) {}

    record ProposedExercise(
            @JsonPropertyDescription("The name exactly as given")
            String name,

            Equipment equipment,
            WeightRule weightRule,

            @JsonPropertyDescription("Fixed base in kg for BASE_PLUS, else null")
            Double baseLoad,

            @JsonPropertyDescription("Usual increment in kg")
            double weightStep,

            List<String> primaryMuscles,
            List<String> secondaryMuscles) {

        Proposal toProposal() {
            return new Proposal(
                    name,
                    equipment,
                    weightRule,
                    baseLoad == null ? null : BigDecimal.valueOf(baseLoad),
                    BigDecimal.valueOf(weightStep),
                    primaryMuscles == null ? List.of() : primaryMuscles,
                    secondaryMuscles == null ? List.of() : secondaryMuscles);
        }
    }
}
