package app.relentless.training;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

// INTEGRATION(M4): move the call onto the ai core (usage ledger, budgets, model per task) once it exists.
/**
 * Asks Claude to propose equipment, muscles, a weight rule and a step for each exercise name
 * (FR-TRN-02). Only exercise names and session names are sent, never personal data. Any failure,
 * or a refusal, gives no proposals, and the import falls back to plain defaults.
 */
@Component
class ClaudeExerciseProposer implements ExerciseProposer {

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

    private final ObjectProvider<AnthropicClient> client;
    private final TrainingProperties properties;

    ClaudeExerciseProposer(ObjectProvider<AnthropicClient> client, TrainingProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public List<Proposal> propose(List<Named> exercises, List<String> muscleKeys) {
        String names = exercises.stream()
                .map(e -> "- " + e.name() + " (session: " + e.session() + ")")
                .collect(Collectors.joining("\n"));
        MessageCreateParams.Builder base = MessageCreateParams.builder()
                .model(properties.proposalModel())
                .maxTokens(16000L)
                .system(SYSTEM)
                .addUserMessage("Muscle keys: " + String.join(", ", muscleKeys) + "\n\nExercises:\n" + names);
        try {
            StructuredMessage<Proposals> reply = client.getObject()
                    .messages()
                    .create(base.outputConfig(Proposals.class).build());
            if (reply.stopReason().map(StopReason.REFUSAL::equals).orElse(false)) {
                log.warn("Exercise proposals were declined");
                return List.of();
            }
            return reply.content().stream()
                    .flatMap(block -> block.text().stream())
                    .flatMap(text -> text.text().exercises().stream())
                    .map(ProposedExercise::toProposal)
                    .toList();
        } catch (AnthropicException | IllegalStateException e) {
            log.warn("Exercise proposals failed: {}", e.getClass().getSimpleName());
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
