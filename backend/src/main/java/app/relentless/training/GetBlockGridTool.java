package app.relentless.training;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code get_block_grid(block)}: the block grid, like the spreadsheet (FR-TRN-16). */
@Component
class GetBlockGridTool implements TrainingTool {

    private final ReportService reports;

    GetBlockGridTool(ReportService reports) {
        this.reports = reports;
    }

    @Override
    public String name() {
        return "get_block_grid";
    }

    @Override
    public String description() {
        return "The training block grid: weeks across, sessions and exercises down, with each cell's sets"
                + " (weight × reps), volume in kg, the previous same session's volume and the % change, plus"
                + " week and block totals. block is \"current\" (the active block), \"previous\" (the one it"
                + " was copied from) or a block id.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(
                Map.of("block", Map.of("type", "string", "description", "\"current\", \"previous\" or a block id")));
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        String block = input.path("block").asString("current");
        return switch (block) {
            case "current" -> reports.blockGrid(userId, null);
            case "previous" -> {
                UUID previous = reports.blockGrid(userId, null).previousBlockId();
                if (previous == null) {
                    throw new IllegalArgumentException("The current block wasn't copied from another block.");
                }
                yield reports.blockGrid(userId, previous);
            }
            default -> {
                try {
                    yield reports.blockGrid(userId, UUID.fromString(block));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("block must be \"current\", \"previous\" or a block id.", e);
                }
            }
        };
    }
}
