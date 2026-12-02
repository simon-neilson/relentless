package app.relentless.training;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code get_program()}: the active block, where it's up to, and the next session (FR-TRN-07). */
@Component
class GetProgramTool implements TrainingTool {

    private final BlockService blocks;
    private final ReportService reports;
    private final WorkoutService workouts;

    GetProgramTool(BlockService blocks, ReportService reports, WorkoutService workouts) {
        this.blocks = blocks;
        this.reports = reports;
        this.workouts = workouts;
    }

    @Override
    public String name() {
        return "get_program";
    }

    @Override
    public String description() {
        return "The active training block: its session templates and their exercises, how many weeks it runs,"
                + " the week it's in, sessions done against those planned, each week's volume, and the next"
                + " session with the volume to beat. A session with a clinicianPlan is a plan a clinician set: follow"
                + " it and never propose a change to it. active is false when there's no active block. Takes no input.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(Map.of());
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        WorkoutApi.NextSession next = workouts.next(userId);
        // The next session is the active block's, so its block id is the active block's.
        UUID blockId = next.blockId();
        if (blockId == null) {
            return new Program(false, null, null, 0, 0, List.of(), null, next);
        }
        BlockApi.BlockItem block = blocks.get(userId, blockId);
        ReportApi.BlockGrid grid = reports.blockGrid(userId, blockId);
        return new Program(
                true,
                block,
                next.weekNo(),
                grid.sessionsDone(),
                grid.sessionsPlanned(),
                grid.weekTotals(),
                grid.blockVolume(),
                next);
    }

    /**
     * @param week the week the next session is in; null once the block is complete
     */
    record Program(
            boolean active,
            BlockApi.@Nullable BlockItem block,
            @Nullable Integer week,
            int sessionsDone,
            int sessionsPlanned,
            List<ReportApi.GridWeek> weeks,
            @Nullable BigDecimal blockVolume,
            WorkoutApi.NextSession next) {}
}
