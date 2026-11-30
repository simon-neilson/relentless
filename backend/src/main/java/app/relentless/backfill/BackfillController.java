package app.relentless.backfill;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.logging.EntriesApi;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Backfilled estimates for gaps in logging, from the weight change across them (FR-BACK-08). */
@RestController
@RequestMapping("/api/v1/estimates")
@Tag(name = "Estimates", description = "Estimates for gaps in logging, from the weight change across them (FR-BACK-08)")
class BackfillController {

    private final BackfillService backfill;

    BackfillController(BackfillService backfill) {
        this.backfill = backfill;
    }

    @GetMapping("/gaps")
    @Operation(
            operationId = "getBackfillGaps",
            summary = "Gaps in logging that weigh-ins bound, with the estimate for each day",
            description = "Nothing is saved. Newest first.")
    BackfillApi.BackfillGapsResponse gaps(CurrentUser user) {
        return backfill.gaps(user.id());
    }

    @GetMapping("/history")
    @Operation(
            operationId = "getBackfillHistory",
            summary = "Every gap in the whole history, with the estimate for each day",
            description =
                    "A dry run: nothing is saved. Oldest first. Ignores when the app was first used (FR-BACK-09).")
    BackfillApi.BackfillHistoryResponse history(CurrentUser user) {
        return backfill.history(user.id());
    }

    @PostMapping("/history")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "saveBackfillHistory",
            summary = "Save every gap in the history as entries",
            description = "Worked out again and saved as one change that can be undone. With no gaps left, a 409.")
    EntriesApi.ChangeResult saveHistory(
            CurrentUser user,
            @Parameter(description = "A retry with the same key returns the first result")
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey) {
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.strip();
        if (key != null && key.length() > 100) {
            throw Problems.badRequest("Idempotency-Key is at most 100 characters.");
        }
        return backfill.saveHistory(user.id(), key);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "saveBackfill",
            summary = "Save a gap's estimate as entries",
            description = "Worked out again and saved as one change that can be undone. A gap that's changed or"
                    + " been filled is a 409.")
    EntriesApi.ChangeResult save(
            CurrentUser user,
            @Parameter(description = "A retry with the same key returns the first result")
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey,
            @Valid @RequestBody BackfillApi.BackfillRequest request) {
        if (request.to().isBefore(request.from())) {
            throw Problems.badRequest("A gap runs forwards.");
        }
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.strip();
        if (key != null && key.length() > 100) {
            throw Problems.badRequest("Idempotency-Key is at most 100 characters.");
        }
        return backfill.save(user.id(), request.from(), request.to(), key);
    }
}
