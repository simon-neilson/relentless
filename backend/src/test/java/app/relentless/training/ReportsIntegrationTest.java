package app.relentless.training;

import static app.relentless.training.SessionLog.s;
import static app.relentless.training.TrainingTestSupport.muscle;
import static app.relentless.training.TrainingTestSupport.strings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The block grid and reports by exercise, muscle, group and session (FR-TRN-16 to FR-TRN-19). */
class ReportsIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Autowired
    private TrainingStats stats;

    @Autowired
    private List<TrainingTool> tools;

    @Autowired
    private JsonMapper mapper;

    @Test
    void theBlockGridMatchesTheSpreadsheet() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        String push = block.get("sessions").get(0).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(14)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        log.session(push, 2, now.minus(Duration.ofDays(7)), LiveSessionIntegrationTest.PUSH_WEEK_2);
        JsonNode live = log.start(push, 3, now.minus(Duration.ofMinutes(30)));
        log.set(live, 0, 1, s("98.2", 8));
        log.set(live, 0, 2, s("88.2", 7));

        JsonNode grid = api.body(api.get("/api/v1/training/block-grid", f.user.accessToken()));

        assertThat(grid.get("name").stringValue()).isEqualTo("Block 4");
        assertThat(strings(grid.get("sessions"), "name"))
                .containsExactly("Push", "Pull", "Legs", "Upper", "Lower/Core");
        JsonNode pushRow = grid.get("sessions").get(0);
        JsonNode cells = pushRow.get("cells");
        assertThat(cells.get(0).get("volume").decimalValue()).isEqualByComparingTo("5235.4");
        assertThat(cells.get(0).get("previousVolume").isNull()).isTrue();
        assertThat(cells.get(1).get("volume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(cells.get(1).get("percentChange").doubleValue()).isEqualTo(-0.6);
        // Week 3 is live: 1,403 of 5,202, 27% of the way.
        assertThat(cells.get(2).get("status").stringValue()).isEqualTo("LIVE");
        assertThat(cells.get(2).get("volume").decimalValue()).isEqualByComparingTo("1403");
        assertThat(cells.get(2).get("progress").doubleValue()).isEqualTo(0.2697);
        assertThat(cells.get(3).get("status").stringValue()).isEqualTo("NOT_DONE");

        JsonNode bench = pushRow.get("exercises").get(0);
        assertThat(bench.get("name").stringValue()).isEqualTo("Unilateral Bench Machine");
        assertThat(bench.get("cells").get(0).get("volume").decimalValue()).isEqualByComparingTo("2382.4");
        JsonNode week2 = bench.get("cells").get(1);
        assertThat(week2.get("volume").decimalValue()).isEqualByComparingTo("2163.2");
        assertThat(week2.get("previousVolume").decimalValue()).isEqualByComparingTo("2382.4");
        assertThat(week2.get("percentChange").doubleValue()).isEqualTo(-9.2);
        assertThat(week2.get("sets")
                        .valueStream()
                        .map(set -> set.get("reps").intValue())
                        .toList())
                .containsExactly(7, 6, 6, 7);
        assertThat(pushRow.get("exercises")
                        .get(1)
                        .get("cells")
                        .get(1)
                        .get("percentChange")
                        .doubleValue())
                .isEqualTo(5.9);
        assertThat(pushRow.get("exercises")
                        .get(2)
                        .get("cells")
                        .get(1)
                        .get("percentChange")
                        .doubleValue())
                .isEqualTo(-3.6);
        assertThat(pushRow.get("exercises")
                        .get(3)
                        .get("cells")
                        .get(1)
                        .get("percentChange")
                        .doubleValue())
                .isEqualTo(9.2);

        JsonNode weeks = grid.get("weekTotals");
        assertThat(weeks.get(1).get("volume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(weeks.get(1).get("previousVolume").decimalValue()).isEqualByComparingTo("5235.4");
        assertThat(weeks.get(0).get("sessionsDone").intValue()).isEqualTo(1);
        assertThat(weeks.get(0).get("sessionsPlanned").intValue()).isEqualTo(5);
        assertThat(grid.get("blockVolume").decimalValue()).isEqualByComparingTo("11840.6");
        assertThat(grid.get("sessionsDone").intValue()).isEqualTo(2);
        assertThat(grid.get("sessionsPlanned").intValue()).isEqualTo(20);
    }

    @Test
    void weekOneComparesWithTheLastBlockAndBlocksCompareWithEachOther() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode first = f.createBlock("Block 3");
        SessionLog log = new SessionLog(f);
        log.session(
                first.get("sessions").get(0).get("id").stringValue(),
                4,
                now.minus(Duration.ofDays(8)),
                LiveSessionIntegrationTest.PUSH_WEEK_2);
        JsonNode next = api.body(api.post(
                "/api/v1/blocks/" + first.get("id").stringValue() + "/copy",
                f.user.accessToken(),
                Map.of("name", "Block 4")));
        api.post("/api/v1/blocks/" + next.get("id").stringValue() + "/activate", f.user.accessToken(), null);
        log.session(
                next.get("sessions").get(0).get("id").stringValue(),
                1,
                now.minus(Duration.ofDays(1)),
                LiveSessionIntegrationTest.PUSH_WEEK_1);

        JsonNode grid = api.body(api.get("/api/v1/training/block-grid", f.user.accessToken()));

        JsonNode week1 = grid.get("sessions").get(0).get("cells").get(0);
        assertThat(week1.get("previousVolume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(week1.get("percentChange").doubleValue()).isEqualTo(0.6);
        assertThat(grid.get("previousBlockVolume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(grid.get("blockPercentChange").doubleValue()).isEqualTo(0.6);

        JsonNode report = api.body(api.get("/api/v1/training/reports/sessions", f.user.accessToken()));
        assertThat(report.get("previousBlockName").stringValue()).isEqualTo("Block 3");
        assertThat(report.get("sessions")
                        .get(0)
                        .get("weeks")
                        .get(0)
                        .get("volume")
                        .decimalValue())
                .isEqualByComparingTo("5235.4");
        assertThat(report.get("sessionsDone").intValue()).isEqualTo(1);
    }

    @Test
    void anExercisesHistoryRecordsAndStalls() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(21)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        log.session(push, 2, now.minus(Duration.ofDays(14)), LiveSessionIntegrationTest.PUSH_WEEK_2);
        log.session(push, 3, now.minus(Duration.ofDays(7)), LiveSessionIntegrationTest.PUSH_WEEK_2);

        JsonNode report = api.body(api.get(
                "/api/v1/training/reports/exercises/" + f.id("Unilateral Bench Machine"), f.user.accessToken()));

        assertThat(report.get("history")).hasSize(3);
        JsonNode first = report.get("history").get(0);
        assertThat(first.get("topLoad").decimalValue()).isEqualByComparingTo("108.2");
        assertThat(first.get("bestE1rm").decimalValue()).isEqualByComparingTo("126.23");
        assertThat(first.get("volume").decimalValue()).isEqualByComparingTo("2382.4");
        JsonNode records = report.get("records");
        assertThat(records.get("heaviestLoad").decimalValue()).isEqualByComparingTo("108.2");
        assertThat(records.get("bestVolume").decimalValue()).isEqualByComparingTo("2382.4");
        assertThat(records.get("mostRepsAtLoad").get(0).get("load").decimalValue())
                .isEqualByComparingTo("108.2");
        assertThat(report.get("bestSets").get(0).get("loadCounted").decimalValue())
                .isEqualByComparingTo("108.2");
        // Weeks 2 and 3 beat neither week 1's e1RM nor its volume.
        assertThat(report.get("stallWeeks").intValue()).isEqualTo(2);

        JsonNode sessions = api.body(api.get("/api/v1/training/reports/sessions?stallWeeks=2", f.user.accessToken()));
        assertThat(strings(sessions.get("stalls"), "name")).contains("Unilateral Bench Machine");
        JsonNode stall = null;
        for (JsonNode s : sessions.get("stalls")) {
            if (s.get("name").stringValue().equals("Unilateral Bench Machine")) {
                stall = s;
            }
        }
        // The best is week 1's 108.2 × 5; the latest is week 3's 98.2 × 7, so nine reps at 98.2
        // would beat it.
        assertThat(stall.get("best").get("loadEntered").decimalValue()).isEqualByComparingTo("108.2");
        assertThat(stall.get("best").get("reps").intValue()).isEqualTo(5);
        assertThat(stall.get("latest").get("loadEntered").decimalValue()).isEqualByComparingTo("98.2");
        assertThat(stall.get("latest").get("reps").intValue()).isEqualTo(7);
        assertThat(stall.get("target").get("loadEntered").decimalValue()).isEqualByComparingTo("98.2");
        assertThat(stall.get("target").get("reps").intValue()).isEqualTo(9);
    }

    @Test
    void reportsListOnlyExercisesWithAHistory() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        String push = block.get("sessions").get(0).get("id").stringValue();
        String pull = block.get("sessions").get(1).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(7)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        // A set in a session that isn't finished yet doesn't count.
        JsonNode live = log.start(pull, 1, now.minus(Duration.ofMinutes(30)));
        log.set(live, 0, 1, s("50", 8));

        JsonNode all = api.body(api.get("/api/v1/exercises", f.user.accessToken()));
        JsonNode logged = api.body(api.get("/api/v1/exercises?logged=true", f.user.accessToken()));

        assertThat(strings(logged.get("exercises"), "name"))
                .hasSize(5)
                .contains("Unilateral Bench Machine")
                .doesNotContain(strings(live.get("exercises"), "name").getFirst());
        assertThat(all.get("exercises").size()).isGreaterThan(5);
    }

    @Test
    void trainingFiguresAreStatsMetrics() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(14)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        log.session(push, 2, now.minus(Duration.ofDays(7)), LiveSessionIntegrationTest.PUSH_WEEK_2);
        String token = f.user.accessToken();

        JsonNode e1rm = api.body(api.get(
                "/api/v1/stats?metric=training.e1rm.unilateral_bench_machine&window=last:30&aggregation=max", token));
        assertThat(e1rm.get("available").booleanValue()).isTrue();
        assertThat(e1rm.get("unit").stringValue()).isEqualTo("kg");
        assertThat(e1rm.get("value").doubleValue()).isEqualTo(126.23);

        JsonNode all = api.body(api.get("/api/v1/stats?metric=training.volume&window=last:30&aggregation=sum", token));
        JsonNode pushOnly =
                api.body(api.get("/api/v1/stats?metric=training.volume.Push&window=last:30&aggregation=sum", token));
        JsonNode oneExercise = api.body(api.get(
                "/api/v1/stats?metric=training.volume.Unilateral_Bench_Machine&window=last:30&aggregation=sum&series=true",
                token));
        assertThat(all.get("daysUsed").intValue()).isEqualTo(2);
        assertThat(pushOnly.get("value").doubleValue())
                .isEqualTo(all.get("value").doubleValue());
        assertThat(oneExercise.get("value").doubleValue())
                .isPositive()
                .isLessThan(all.get("value").doubleValue());
        assertThat(oneExercise.get("series").get(0).get("value").doubleValue()).isEqualTo(2382.4);

        assertThat(api.get("/api/v1/stats?metric=training.e1rm.no_such_lift&window=last:30&aggregation=max", token))
                .hasStatus(org.springframework.http.HttpStatus.BAD_REQUEST);
    }

    @Test
    void volumeCountsFullyForPrimaryMusclesAndHalfForSecondary() {
        TrainingFixture f = TrainingFixture.library(api);
        api.patch(
                "/api/v1/exercises/" + f.id("Unilateral Bench Machine"),
                f.user.accessToken(),
                Map.of(
                        "muscles",
                        List.of(
                                Map.of("muscleId", muscle(api, f.user, "mid_chest"), "role", "PRIMARY"),
                                Map.of("muscleId", muscle(api, f.user, "triceps"), "role", "SECONDARY"))));
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f)
                .session(push, 2, now.minus(Duration.ofHours(3)), LiveSessionIntegrationTest.PUSH_WEEK_2);
        // The week the session counts in, so the test holds at the turn of a week.
        String until = "&until=" + done.get("occurredOn").stringValue();

        JsonNode byMuscle =
                api.body(api.get("/api/v1/training/reports/muscles?by=muscle&weeks=1" + until, f.user.accessToken()));

        JsonNode chest = row(byMuscle, "mid_chest");
        assertThat(chest.get("volume").get(0).decimalValue()).isEqualByComparingTo("2163.2");
        assertThat(chest.get("sets").get(0).decimalValue()).isEqualByComparingTo("4");
        JsonNode triceps = row(byMuscle, "triceps");
        assertThat(triceps.get("volume").get(0).decimalValue()).isEqualByComparingTo("1081.6");
        assertThat(triceps.get("sets").get(0).decimalValue()).isEqualByComparingTo("2");
        assertThat(shade(byMuscle, "mid_chest")).isEqualTo(1.0);
        assertThat(shade(byMuscle, "triceps")).isEqualTo(0.5);
        assertThat(shade(byMuscle, "quads")).isZero();

        JsonNode byGroup =
                api.body(api.get("/api/v1/training/reports/muscles?by=group&weeks=1" + until, f.user.accessToken()));
        assertThat(strings(byGroup.get("rows"), "key"))
                .containsExactly("chest", "back", "shoulders", "arms", "legs", "core");
        assertThat(row(byGroup, "arms").get("volume").get(0).decimalValue()).isEqualByComparingTo("1081.6");

        api.patch("/api/v1/settings", f.user.accessToken(), Map.of("training.secondaryMuscleWeight", 0.25));
        JsonNode quarter =
                api.body(api.get("/api/v1/training/reports/muscles?by=muscle&weeks=1" + until, f.user.accessToken()));
        assertThat(row(quarter, "triceps").get("volume").get(0).decimalValue()).isEqualByComparingTo("540.8");
    }

    @Test
    void theStatsServiceAndToolsReadTheSameFigures() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f)
                .session(push, 2, now.minus(Duration.ofHours(3)), LiveSessionIntegrationTest.PUSH_WEEK_2);
        LocalDate day = LocalDate.parse(done.get("occurredOn").stringValue());
        api.patch(
                "/api/v1/exercises/" + f.id("Incline smith press"),
                f.user.accessToken(),
                Map.of("aliases", List.of("ISP")));

        assertThat(stats.volume(f.user.id(), day.minusDays(7), day, null, null))
                .containsExactly(new TrainingStats.DailyValue(day, new BigDecimal("5202.20")));
        assertThat(stats.volume(f.user.id(), day, day, "push", java.util.UUID.fromString(f.id("Incline smith press"))))
                .extracting(TrainingStats.DailyValue::value)
                .containsExactly(new BigDecimal("1170.00"));
        assertThat(stats.volume(f.user.id(), day, day, "Pull", null)).isEmpty();
        assertThat(stats.bestE1rm(f.user.id(), java.util.UUID.fromString(f.id("Incline smith press")), day, day))
                .extracting(TrainingStats.DailyValue::value)
                .containsExactly(new BigDecimal("54.67"));
        assertThat(stats.workouts(f.user.id(), day, day)).hasSize(1);

        assertThat(tools)
                .extracting(TrainingTool::name)
                .contains(
                        "get_program",
                        "get_session",
                        "compare_sessions",
                        "get_block_grid",
                        "get_exercise_history",
                        "get_muscle_volume");
        ReportApi.BlockGrid grid =
                (ReportApi.BlockGrid) tool("get_block_grid").call(f.user.id(), input(Map.of("block", "current")));
        assertThat(grid.weekTotals().get(1).volume()).isEqualByComparingTo("5202.2");
        ReportApi.ExerciseReport incline = (ReportApi.ExerciseReport)
                tool("get_exercise_history").call(f.user.id(), input(Map.of("exercise", "isp", "weeks", 4)));
        assertThat(incline.name()).isEqualTo("Incline smith press");
        assertThat(incline.history()).hasSize(1);
        ReportApi.MuscleReport muscles = (ReportApi.MuscleReport)
                tool("get_muscle_volume").call(f.user.id(), input(Map.of("weeks", 2, "by", "group")));
        assertThat(muscles.by()).isEqualTo("group");
        assertThatThrownBy(() -> tool("get_exercise_history")
                        .call(f.user.id(), input(Map.of("exercise", "deadlift", "weeks", 4))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No exercise is called that.");
        assertThatThrownBy(() -> tool("get_block_grid").call(f.user.id(), input(Map.of("block", "previous"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(tool("get_muscle_volume").inputSchema()).containsEntry("additionalProperties", false);

        GetProgramTool.Program program =
                (GetProgramTool.Program) tool("get_program").call(f.user.id(), input(Map.of()));
        assertThat(program.active()).isTrue();
        assertThat(program.block().name()).isEqualTo("Block 4");
        assertThat(program.sessionsDone()).isEqualTo(1);
        assertThat(program.next().name()).isNotBlank();
        GetSessionTool.Sessions byDate = (GetSessionTool.Sessions)
                tool("get_session").call(f.user.id(), input(nulls("id", null, "date", day.toString())));
        assertThat(byDate.sessions()).singleElement().satisfies(s -> {
            assertThat(s.id().toString()).isEqualTo(done.get("id").stringValue());
            assertThat(s.volume()).isEqualByComparingTo("5202.2");
        });
        GetSessionTool.Sessions byId = (GetSessionTool.Sessions) tool("get_session")
                .call(f.user.id(), input(nulls("id", done.get("id").stringValue(), "date", null)));
        assertThat(byId.sessions()).hasSize(1);
        CompareSessionsTool.Comparison compared = (CompareSessionsTool.Comparison)
                tool("compare_sessions").call(f.user.id(), input(Map.of("template", "push", "weekA", 1, "weekB", 2)));
        assertThat(compared.weekA().volume()).isNull();
        assertThat(compared.weekB().volume()).isEqualByComparingTo("5202.2");
        assertThat(compared.weekB().exercises())
                .anySatisfy(e -> assertThat(e.name()).isEqualTo("Incline smith press"));
        assertThatThrownBy(() -> tool("compare_sessions")
                        .call(f.user.id(), input(Map.of("template", "Legs day", "weekA", 1, "weekB", 2))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("The block has no session called \"Legs day\"");
        assertThatThrownBy(() -> tool("compare_sessions")
                        .call(f.user.id(), input(Map.of("template", "push", "weekA", 1, "weekB", 9))))
                .isInstanceOf(IllegalArgumentException.class);

        // Another user's tools see nothing of this user's.
        TrainingFixture other = TrainingFixture.library(api);
        assertThat(stats.volume(other.user.id(), day.minusDays(7), day, null, null))
                .isEmpty();
        assertThatThrownBy(() -> tool("get_session")
                        .call(other.user.id(), input(nulls("id", done.get("id").stringValue(), "date", null))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("There's no session with that id.");
        assertThatThrownBy(() ->
                        tool("get_session").call(other.user.id(), input(nulls("id", null, "date", day.toString()))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(((GetProgramTool.Program) tool("get_program").call(other.user.id(), input(Map.of()))).active())
                .isFalse();
    }

    private static Map<String, Object> nulls(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> map = new java.util.HashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return map;
    }

    private TrainingTool tool(String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    private JsonNode input(Map<String, Object> values) {
        return mapper.valueToTree(values);
    }

    private static JsonNode row(JsonNode report, String key) {
        return report.get("rows")
                .valueStream()
                .filter(r -> r.get("key").stringValue().equals(key))
                .findFirst()
                .orElseThrow();
    }

    private static double shade(JsonNode report, String key) {
        return report.get("bodyMap")
                .valueStream()
                .filter(r -> r.get("muscleKey").stringValue().equals(key))
                .findFirst()
                .orElseThrow()
                .get("intensity")
                .doubleValue();
    }
}
