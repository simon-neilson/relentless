package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** Exercise proposals on the AI core (FR-TRN-02): the import task's settings, the budget and the ledger. */
@Import(AiTestConfig.class)
class ClaudeExerciseProposerIntegrationTest extends IntegrationTest {

    private static final List<ExerciseProposer.Named> NAMES =
            List.of(new ExerciseProposer.Named("Incline DB press", "Push"));

    @Autowired
    private ClaudeExerciseProposer proposer;

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private AiTestConfig.StubBudget budget;

    @AfterEach
    void reset() {
        claude.reset();
        budget.paused.clear();
    }

    @Test
    void proposesUnderTheImportTaskAndRecordsTheCall() {
        TestUser user = Consents.consentedUser(api);
        claude.enqueue("training/exercise_proposals");

        List<ExerciseProposer.Proposal> proposals = proposer.propose(user.id(), NAMES, List.of("chest", "triceps"));

        assertThat(proposals).singleElement().satisfies(p -> {
            assertThat(p.name()).isEqualTo("Incline DB press");
            assertThat(p.equipment()).isEqualTo(Equipment.DUMBBELL);
            assertThat(p.weightRule()).isEqualTo(WeightRule.DUMBBELL_PAIR);
            assertThat(p.weightStep()).isEqualByComparingTo(BigDecimal.valueOf(2));
            assertThat(p.primaryMuscles()).containsExactly("chest");
        });
        assertThat(claude.requests().get(0).model().asString()).isEqualTo("claude-sonnet-5-5");
        assertThat(ownerJdbc().queryForList("select task, model from app.usage_ledger where user_id = ?", user.id()))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.get("task")).isEqualTo(ClaudeExerciseProposer.TASK);
                    assertThat(row.get("model")).isEqualTo("claude-sonnet-5-5");
                });
    }

    @Test
    void aPausedBudgetOrATaskTurnedOffGivesPlainDefaults() {
        TestUser paused = Consents.consentedUser(api);
        budget.paused.add(paused.id());
        TestUser off = Consents.consentedUser(api);
        api.patch("/api/v1/ai/tasks/import_map", off.accessToken(), Map.of("enabled", false));

        assertThat(proposer.propose(paused.id(), NAMES, List.of("chest"))).isEmpty();
        assertThat(proposer.propose(off.id(), NAMES, List.of("chest"))).isEmpty();
        assertThat(claude.requests()).isEmpty();
    }
}
