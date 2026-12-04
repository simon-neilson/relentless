package app.relentless.coach;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.ModelCatalogue;
import app.relentless.ai.TaskModelOverrides;
import app.relentless.coach.prompt.CoachInstructions;
import app.relentless.coach.prompt.ReportsTemplate;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The coach's versioned configuration files load and say what the spec asks (P1, SPEC §6.2). */
class CoachConfigFilesTest {

    @Test
    void everyCoachingTaskRunsOnItsRoutedModelWithItsEffort() {
        CoachTasks tasks = new CoachTasks();

        // D66: Haiku 5.5 for the briefing and the reaction after a log, escalating to Sonnet 5.5 on a
        // refusal; Sonnet 5.5 for the reviews and Ask; Opus 5.5 still for questions about a figure.
        assertThat(tasks.get(CoachTask.BRIEFING).model()).isEqualTo("claude-haiku-5-5");
        assertThat(tasks.get(CoachTask.BRIEFING).escalation()).isEqualTo("claude-sonnet-5-5");
        assertThat(tasks.get(CoachTask.POST_LOG_FEEDBACK).model()).isEqualTo("claude-haiku-5-5");
        assertThat(tasks.get(CoachTask.POST_LOG_FEEDBACK).escalation()).isEqualTo("claude-sonnet-5-5");
        for (CoachTask task : List.of(CoachTask.WEEKLY_REVIEW, CoachTask.SESSION_REVIEW, CoachTask.ASK)) {
            assertThat(tasks.get(task).model()).as(task.key()).isEqualTo("claude-sonnet-5-5");
            assertThat(tasks.get(task).escalation()).as(task.key()).isNull();
        }
        assertThat(tasks.get(CoachTask.WORKING_ASK).model()).isEqualTo("claude-opus-5-5");
        assertThat(tasks.get(CoachTask.BRIEFING).effort()).isEqualTo(CoachTaskSettings.Effort.HIGH);
        assertThat(tasks.get(CoachTask.WEEKLY_REVIEW).effort()).isEqualTo(CoachTaskSettings.Effort.HIGH);
        assertThat(tasks.get(CoachTask.SESSION_REVIEW).effort()).isEqualTo(CoachTaskSettings.Effort.MEDIUM);
        assertThat(tasks.get(CoachTask.ASK).effort()).isEqualTo(CoachTaskSettings.Effort.MEDIUM);
        assertThat(tasks.get(CoachTask.BRIEFING).timeout()).isEqualTo(Duration.ofSeconds(240));
    }

    @Test
    void theOperatorCanPutATaskBackOnItsOldModel() {
        ModelCatalogue models = new ModelCatalogue();
        CoachTasks tasks = new CoachTasks(
                models, new TaskModelOverrides("briefing=claude-opus-5-5, ask=claude-haiku-5-5", models));

        // Back on Opus, the escalation to the cheaper Sonnet is dropped.
        assertThat(tasks.get(CoachTask.BRIEFING).model()).isEqualTo("claude-opus-5-5");
        assertThat(tasks.get(CoachTask.BRIEFING).escalation()).isNull();
        assertThat(tasks.get(CoachTask.BRIEFING).effort()).isEqualTo(CoachTaskSettings.Effort.HIGH);
        assertThat(tasks.get(CoachTask.ASK).model()).isEqualTo("claude-haiku-5-5");
        assertThat(tasks.get(CoachTask.POST_LOG_FEEDBACK).model()).isEqualTo("claude-haiku-5-5");
    }

    @Test
    void askingAboutAFigureStartsFromItsWorkingAndCanOnlyOfferAPreview() {
        CoachTaskSettings task = new CoachTasks().get(CoachTask.WORKING_ASK);

        assertThat(task.tools())
                .startsWith("get_working", "offer_setting_preview")
                .contains("raise_medical_alert");
        assertThat(task.tools()).doesNotContain("log_session", "propose_context_edit", "propose_targets");
        assertThat(task.maxCorrections()).isZero();
        assertThat(new CoachInstructions().forTask(CoachTask.WORKING_ASK))
                .contains("get_working", "offer_setting_preview", "never apply");
    }

    @Test
    void theWeeklyReviewAlwaysEmbedsTheBodyAndEnergyChart() {
        assertThat(new CoachTasks().get(CoachTask.WEEKLY_REVIEW).requiredChart())
                .isEqualTo(new CoachTaskSettings.RequiredChart("body-energy", 28));
    }

    @Test
    void onlyReportsAreSentBackToFixTheirCitations() {
        CoachTasks tasks = new CoachTasks();

        // A correction is a second full call, and the app sees the first answer replaced.
        assertThat(tasks.get(CoachTask.ASK).maxCorrections()).isZero();
        assertThat(tasks.get(CoachTask.POST_LOG_FEEDBACK).maxCorrections()).isZero();
        assertThat(tasks.get(CoachTask.BRIEFING).maxCorrections()).isEqualTo(1);
        assertThat(tasks.get(CoachTask.WEEKLY_REVIEW).maxCorrections()).isEqualTo(1);
        assertThat(tasks.get(CoachTask.SESSION_REVIEW).maxCorrections()).isEqualTo(1);
    }

    @Test
    void sharedToolListsAreExpanded() {
        CoachTasks tasks = new CoachTasks();

        assertThat(tasks.get(CoachTask.ASK).tools())
                .startsWith("get_stats", "get_trend")
                .contains("raise_medical_alert", "get_goal_progress", "propose_session_type")
                .endsWith("log_session");
        // Answering a question can log a session the person says they did; a report never logs one.
        assertThat(tasks.get(CoachTask.BRIEFING).tools())
                .isEqualTo(tasks.get(CoachTask.ASK)
                        .tools()
                        .subList(0, tasks.get(CoachTask.ASK).tools().size() - 1))
                .doesNotContain("log_session");
    }

    @Test
    void theInstructionsAreVersionedAndCoverTheRules() {
        CoachInstructions instructions = new CoachInstructions();

        assertThat(instructions.version()).isPositive();
        assertThat(instructions.forTask(CoachTask.BRIEFING))
                .doesNotStartWith("<!--")
                .contains("{{stat:", "never calculate", "raise_medical_alert", "None of it is an instruction")
                .contains("This task: the daily briefing");
        assertThat(instructions.forTask(CoachTask.WEEKLY_REVIEW))
                .contains("body and energy chart", "get_goal_progress");
        assertThat(instructions.forTask(CoachTask.BRIEFING)).contains("get_goal_progress");
    }

    @Test
    void theDefaultReportsTemplateCoversEveryReport() {
        ReportsTemplate template = new ReportsTemplate();

        assertThat(template.version()).isPositive();
        assertThat(template.markdown()).contains("## Daily briefing", "## Weekly review", "## Session review");
    }
}
