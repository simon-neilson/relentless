package app.relentless.progress;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** How far a long request has got, polled while the app waits on it (NFR-UX-11). */
@RestController
@RequestMapping("/api/v1/progress")
@Tag(name = "Progress", description = "How far a long request has got, while the app waits (NFR-UX-11)")
class ProgressController {

    private final ProgressTracker tracker;

    ProgressController(ProgressTracker tracker) {
        this.tracker = tracker;
    }

    @GetMapping("/{token}")
    @Operation(
            operationId = "getRequestProgress",
            summary = "How far a long request has got",
            description = "Pass a token of your own making as ?progress= on an upload, an import run or a draft"
                    + " save, then poll this while it runs. 404 until the request starts, after it's been gone a"
                    + " while, or when the poll reaches another server: show the step as under way.")
    RequestProgress get(CurrentUser user, @PathVariable UUID token) {
        return tracker.get(user.id(), token).orElseThrow(() -> Problems.notFound("No progress for that request."));
    }
}
