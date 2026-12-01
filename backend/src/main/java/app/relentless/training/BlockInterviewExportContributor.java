package app.relentless.training;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every block interview with its answers and drafts in the clear (FR-DATA-01). */
@Component
@Order(73)
class BlockInterviewExportContributor implements ExportContributor {

    private final BlockInterviewService interviews;

    BlockInterviewExportContributor(BlockInterviewService interviews) {
        this.interviews = interviews;
    }

    @Override
    public String section() {
        return "blockInterviews";
    }

    @Override
    public List<BlockInterviewService.ExportedBlockInterview> export(UUID userId) {
        return interviews.export(userId);
    }
}
