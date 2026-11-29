package app.relentless.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code compare_sessions(template, weekA, weekB)}: one session of the block in two weeks (FR-TRN-16). */
@Component
class CompareSessionsTool implements TrainingTool {

    private final ReportService reports;

    CompareSessionsTool(ReportService reports) {
        this.reports = reports;
    }

    @Override
    public String name() {
        return "compare_sessions";
    }

    @Override
    public String description() {
        return "One session template of the active block (such as Push) compared between two of its weeks:"
                + " each week's volume and each exercise's sets (weight × reps) and volume, with the change from"
                + " weekA to weekB. template is the session's name as the block has it.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(Map.of(
                "template", Map.of("type", "string", "description", "The session's name, such as Push"),
                "weekA", Map.of("type", "integer", "description", "The earlier week, from 1"),
                "weekB", Map.of("type", "integer", "description", "The later week")));
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        String template = input.path("template").asString("").trim();
        int weekA = input.path("weekA").asInt(0);
        int weekB = input.path("weekB").asInt(0);
        ReportApi.BlockGrid grid = reports.blockGrid(userId, null);
        if (weekA < 1 || weekB < 1 || weekA > grid.weeks() || weekB > grid.weeks()) {
            throw new IllegalArgumentException(
                    "weekA and weekB must be weeks of the block, 1 to " + grid.weeks() + ".");
        }
        ReportApi.GridSession session = grid.sessions().stream()
                .filter(s -> s.name().toLowerCase(Locale.ROOT).equals(template.toLowerCase(Locale.ROOT)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The block has no session called \"" + template
                        + "\". Its sessions: "
                        + String.join(
                                ", ",
                                grid.sessions().stream()
                                        .map(ReportApi.GridSession::name)
                                        .toList())
                        + "."));
        Week a = week(session, weekA);
        Week b = week(session, weekB);
        return new Comparison(grid.name(), session.name(), a, b, change(a.volume(), b.volume()), percent(a, b));
    }

    private static Week week(ReportApi.GridSession session, int week) {
        ReportApi.GridCell cell = session.cells().stream()
                .filter(c -> c.week() == week)
                .findFirst()
                .orElse(null);
        List<ExerciseWeek> exercises = session.exercises().stream()
                .map(exercise -> exercise.cells().stream()
                        .filter(c -> c.week() == week)
                        .findFirst()
                        .map(c -> new ExerciseWeek(exercise.name(), c.sets(), c.volume()))
                        .orElse(new ExerciseWeek(exercise.name(), List.of(), null)))
                .toList();
        return new Week(
                week,
                cell == null ? null : cell.status(),
                cell == null ? null : cell.occurredOn(),
                cell == null ? null : cell.workoutId(),
                cell == null ? null : cell.volume(),
                exercises);
    }

    private static @Nullable BigDecimal change(@Nullable BigDecimal a, @Nullable BigDecimal b) {
        return a == null || b == null ? null : b.subtract(a);
    }

    private static @Nullable Double percent(Week a, Week b) {
        BigDecimal before = a.volume();
        BigDecimal after = b.volume();
        if (before == null || after == null || before.signum() == 0) {
            return null;
        }
        return after.subtract(before)
                .multiply(BigDecimal.valueOf(100))
                .divide(before, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    record Comparison(
            String block,
            String template,
            Week weekA,
            Week weekB,
            @Nullable BigDecimal volumeChange,
            @Nullable Double percentChange) {}

    /** @param status the cell's status, such as done or planned; null if the block has no such week */
    record Week(
            int week,
            ReportApi.@Nullable CellStatus status,
            java.time.@Nullable LocalDate occurredOn,
            @Nullable UUID workoutId,
            @Nullable BigDecimal volume,
            List<ExerciseWeek> exercises) {}

    record ExerciseWeek(
            String name,
            List<ReportApi.GridSet> sets,
            @Nullable BigDecimal volume) {}
}
