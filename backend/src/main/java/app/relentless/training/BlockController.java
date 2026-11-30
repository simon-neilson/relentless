package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/blocks")
@Tag(name = "Training")
class BlockController {

    private final BlockService blocks;

    BlockController(BlockService blocks) {
        this.blocks = blocks;
    }

    @GetMapping
    @Operation(operationId = "listBlocks", summary = "Your training blocks, newest first")
    BlockApi.BlocksResponse list(CurrentUser user) {
        return blocks.list(user.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createBlock",
            summary = "Save a new block",
            description = "Sessions × weeks, 1 to 6 sets per exercise. It becomes the active block if there is none.")
    BlockApi.BlockItem create(CurrentUser user, @Valid @RequestBody BlockApi.SaveBlockRequest request) {
        return blocks.create(user.id(), request);
    }

    @GetMapping("/templates")
    @Operation(
            operationId = "listSplitTemplates",
            summary = "The standard splits a new block can start from",
            description = "Push/Pull/Legs + Upper/Lower, Push/Pull/Legs, Upper/Lower, Full Body and more.")
    BlockApi.SplitTemplatesResponse templates() {
        return blocks.templates();
    }

    @PostMapping("/templates/{key}/draft")
    @Operation(
            operationId = "draftBlockFromTemplate",
            summary = "Fill in a new block from a split, to edit before saving",
            description = "Named after the split. Its exercises come from your library; any you don't have yet are"
                    + " added from the starter library. The block isn't saved until you create it.")
    BlockApi.BlockDraft draft(CurrentUser user, @PathVariable String key) {
        return blocks.draft(user.id(), key);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getBlock", summary = "One block with its sessions")
    BlockApi.BlockItem get(CurrentUser user, @PathVariable UUID id) {
        return blocks.get(user.id(), id);
    }

    @PutMapping("/{id}")
    @Operation(
            operationId = "updateBlock",
            summary = "Save changes to a block",
            description = "Sessions and exercises sent with their id keep it; any left out are removed.")
    BlockApi.BlockItem update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody BlockApi.SaveBlockRequest request) {
        return blocks.update(user.id(), id, request);
    }

    @PostMapping("/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "copyBlock", summary = "Start a new block by copying this one")
    BlockApi.BlockItem copy(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) BlockApi.CopyBlockRequest request) {
        return blocks.copy(user.id(), id, request);
    }

    @PostMapping("/{id}/activate")
    @Operation(operationId = "activateBlock", summary = "Start this block; the one running is completed")
    BlockApi.BlockItem activate(CurrentUser user, @PathVariable UUID id) {
        return blocks.activate(user.id(), id);
    }

    @PostMapping("/{id}/end")
    @Operation(operationId = "endBlock", summary = "End this block, early or on time")
    BlockApi.BlockItem end(CurrentUser user, @PathVariable UUID id) {
        return blocks.end(user.id(), id);
    }
}
