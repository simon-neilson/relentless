package app.relentless.training;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every training block with its sessions (FR-DATA-01). */
@Component
@Order(71)
class BlockExportContributor implements ExportContributor {

    private final BlockService blocks;

    BlockExportContributor(BlockService blocks) {
        this.blocks = blocks;
    }

    @Override
    public String section() {
        return "trainingBlocks";
    }

    @Override
    public BlockApi.BlocksResponse export(UUID userId) {
        return blocks.list(userId);
    }
}
