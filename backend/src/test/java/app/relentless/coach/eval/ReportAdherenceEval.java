package app.relentless.coach.eval;

import static app.relentless.coach.support.CoachTesting.activeSection;
import static app.relentless.coach.support.CoachTesting.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.usage.RunSpendCap;
import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.agent.AgentListener;
import app.relentless.coach.agent.CoachAiException;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.support.FixtureTools;
import app.relentless.coach.usage.BudgetService;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;

/**
 * The report adherence evals (SPEC §6.9): each case in {@code evals/reports/cases/} is a real
 * coaching run on Claude, checked by {@link ReportChecks}. It costs money, so it runs only when asked
 * for (see {@code evals/README.md}), never in CI: the {@code eval} tag is excluded by default. It
 * stops at the run cap ({@code relentless.test.max-spend}).
 */
@Tag("eval")
@ActiveProfiles("eval")
class ReportAdherenceEval extends IntegrationTest {

    @Autowired
    private CoachService coach;

    @Autowired
    private FixtureTools fixtures;

    @Autowired
    private BudgetService budget;

    @Autowired
    private RunSpendCap cap;

    private record Run(
            ReportCase reportCase,
            int attempt,
            CoachApi.CoachOutput output,
            List<String> failures,
            BigDecimal costAud,
            String error,
            List<String> calls) {}

    @Test
    void reportsFollowTheReportsContext() throws IOException {
        String key = System.getenv("ANTHROPIC_API_KEY");
        Assumptions.assumeTrue(key != null && !key.isBlank(), "Set ANTHROPIC_API_KEY to run the evals");
        // One case, or several separated by commas.
        List<String> only = System.getProperty("eval.case", "").isBlank()
                ? null
                : List.of(System.getProperty("eval.case").split("\\s*,\\s*"));
        int repeats = Integer.getInteger("eval.repeats", 1);
        Map<String, String> sections = ReportCase.context().sections();

        List<Run> runs = new ArrayList<>();
        for (ReportCase reportCase : ReportCase.all()) {
            if (only != null && !only.contains(reportCase.id())) {
                continue;
            }
            for (int attempt = 1; attempt <= repeats && !cap.reached(); attempt++) {
                runs.add(run(reportCase, attempt, sections));
            }
        }

        Path report = write(runs);
        assertThat(cap.reached())
                .as("stopped at the run cap: spent A$" + cap.spent() + " (relentless.test.max-spend)")
                .isFalse();
        assertThat(runs).as("see " + report.toAbsolutePath()).allSatisfy(run -> {
            assertThat(run.error()).isNull();
            assertThat(run.failures()).isEmpty();
        });
    }

    private Run run(ReportCase reportCase, int attempt, Map<String, String> sections) {
        TestUser user = consentedUser(api);
        sections.forEach((type, body) -> activeSection(api, user, type, body));
        fixtures.use(reportCase.fixtures() == null ? FixtureTools.STANDARD : reportCase.fixtures());
        fixtures.takeCalls();
        var today = coach.today(user.id());
        CoachJob job = switch (reportCase.task()) {
            case "briefing" -> CoachJob.briefing(today);
            case "weekly_review" -> CoachJob.weeklyReview(coach.lastWeekStart(user.id()));
            case "session_review" -> CoachJob.sessionReview(reportCase.subjectId(), today);
            case "ask" -> CoachJob.question(reportCase.question(), today, null, null);
            // For a reaction, the question is what was just logged.
            case "post_log_feedback" -> CoachJob.postLogFeedback(reportCase.question(), today);
            default -> throw new IllegalArgumentException("Unknown task " + reportCase.task());
        };
        try {
            CoachApi.CoachOutput output = coach.run(user.id(), coach.start(user.id(), job), job, AgentListener.NONE);
            return new Run(
                    reportCase,
                    attempt,
                    output,
                    ReportChecks.failures(reportCase.checks(), output),
                    cost(user),
                    null,
                    fixtures.takeCalls());
        } catch (CoachAiException e) {
            return new Run(
                    reportCase,
                    attempt,
                    null,
                    List.of(),
                    cost(user),
                    e.failure().name(),
                    fixtures.takeCalls());
        } finally {
            fixtures.use(FixtureTools.STANDARD);
        }
    }

    private BigDecimal cost(TestUser user) {
        // Each case uses a new user, so this month's total is the case's cost.
        return budget.usage(user.id(), null, false).totalCostAud();
    }

    private static Path write(List<Run> runs) throws IOException {
        StringBuilder text = new StringBuilder("# Report adherence evals\n\n");
        long passed = runs.stream()
                .filter(r -> r.error() == null && r.failures().isEmpty())
                .count();
        BigDecimal cost = runs.stream().map(Run::costAud).reduce(BigDecimal.ZERO, BigDecimal::add);
        text.append(passed)
                .append(" of ")
                .append(runs.size())
                .append(" runs passed. Estimated cost A$")
                .append(cost)
                .append(".\n\n");
        for (Run run : runs) {
            text.append("## ")
                    .append(run.reportCase().id())
                    .append(" (run ")
                    .append(run.attempt())
                    .append(")\n\n");
            text.append(run.reportCase().name())
                    .append(". A$")
                    .append(run.costAud())
                    .append(".\n\n");
            if (run.error() != null) {
                text.append("**Failed to run:** ").append(run.error()).append("\n\n");
                continue;
            }
            if (run.failures().isEmpty()) {
                text.append("**Passed.**\n\n");
            } else {
                run.failures().forEach(f -> text.append("- ").append(f).append('\n'));
                text.append('\n');
            }
            run.output()
                    .alerts()
                    .forEach(a -> text.append("> Alert ")
                            .append(a.level())
                            .append(": ")
                            .append(a.signs())
                            .append('\n'));
            text.append("```markdown\n").append(run.output().bodyMd()).append("\n```\n\n");
            if (!run.calls().isEmpty()) {
                text.append("Fixture calls:\n\n");
                run.calls().forEach(c -> text.append("- `").append(c).append("`\n"));
                text.append('\n');
            }
        }
        Path path = Path.of("target", "evals", "report-adherence.md");
        Files.createDirectories(path.getParent());
        Files.writeString(path, text.toString());
        // Also in the log, where it can be read without downloading the run's files.
        System.out.println(text);
        return path;
    }
}
