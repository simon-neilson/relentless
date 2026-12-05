package app.relentless.changes;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Changes", description = "What changed since an app last looked (§8.10, FR-SYNC-03)")
class ChangesController {

    private final ChangeFeed feed;

    ChangesController(ChangeFeed feed) {
        this.feed = feed;
    }

    @GetMapping("/sync/changes")
    @Operation(
            operationId = "getSyncChanges",
            summary = "What changed since a cursor",
            description = "The person's records changed since the cursor, oldest first, each once: its kind, id,"
                    + " version and whether it was deleted, never its contents. Without since, nothing yet and"
                    + " the cursor to start from. With more, ask again from the cursor. With reset, reload"
                    + " what's shown, then ask from the cursor.")
    ChangesApi.SyncChanges changes(
            CurrentUser user,
            @RequestParam(required = false) @Nullable Long since,
            @RequestParam(required = false) @Nullable Integer limit) {
        return feed.since(user.id(), since, limit);
    }
}
