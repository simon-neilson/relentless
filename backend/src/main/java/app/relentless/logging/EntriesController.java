package app.relentless.logging;

import app.relentless.common.web.CurrentUser;
import app.relentless.history.ChangeOrigin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Days and entries, for forms and taps (SPEC §8.5). Typed and spoken input goes through the assistant. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Entries", description = "Food, activity and measurements, by day (FR-FOOD-06, FR-ACT-02, FR-MEAS-02)")
class EntriesController {

    private static final String IDEMPOTENCY = "Idempotency-Key";

    private final EntryService entries;
    private final DayService days;

    EntriesController(EntryService entries, DayService days) {
        this.entries = entries;
        this.days = days;
    }

    @GetMapping("/days/{date}")
    @Operation(operationId = "getDay", summary = "A day, its status, totals and entries")
    EntriesApi.DayView day(CurrentUser user, @PathVariable LocalDate date) {
        return days.get(user.id(), date);
    }

    @GetMapping("/days")
    @Operation(operationId = "getDays", summary = "A summary of each day in a range, for the day picker")
    EntriesApi.DaysResponse range(CurrentUser user, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return days.range(user.id(), from, to);
    }

    @GetMapping("/days/gaps")
    @Operation(
            operationId = "getDayGaps",
            summary = "Recent days with nothing logged",
            description = "For the \"tell me roughly what happened\" prompt (FR-BACK-07).")
    EntriesApi.GapsResponse gaps(CurrentUser user) {
        return days.gaps(user.id());
    }

    @PostMapping("/days/{date}/close")
    @Operation(operationId = "closeDay", summary = "Finish logging a day")
    EntriesApi.DayView close(CurrentUser user, @PathVariable LocalDate date) {
        return days.close(user.id(), date);
    }

    @PostMapping("/days/{date}/reopen")
    @Operation(operationId = "reopenDay", summary = "Open a closed day again")
    EntriesApi.DayView reopen(CurrentUser user, @PathVariable LocalDate date) {
        return days.reopen(user.id(), date);
    }

    @GetMapping("/entries")
    @Operation(operationId = "getEntries", summary = "Entries dated in a range, in time order")
    EntriesApi.EntriesResponse list(
            CurrentUser user,
            @RequestParam LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Set<EntryKind> kinds,
            @RequestParam(defaultValue = "false") boolean includeDeleted) {
        return entries.list(user.id(), from, to, kinds, includeDeleted);
    }

    @GetMapping("/entries/{id}")
    @Operation(operationId = "getEntry", summary = "One entry")
    EntriesApi.Entry get(CurrentUser user, @PathVariable UUID id) {
        return entries.get(user.id(), id);
    }

    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "logEntries",
            summary = "Log entries from a form or a tap",
            description =
                    "Saved as one change that can be undone. Send an Idempotency-Key so a retry never logs twice.")
    EntriesApi.ChangeResult log(
            CurrentUser user,
            @Parameter(description = "A retry with the same key returns the first result")
                    @RequestHeader(value = IDEMPOTENCY, required = false)
                    String idempotencyKey,
            @Valid @RequestBody EntriesApi.LogRequest request) {
        return entries.log(user.id(), request, ChangeMeta.of(ChangeOrigin.FORM, key(idempotencyKey)));
    }

    @PatchMapping("/entries/{id}")
    @Operation(operationId = "updateEntry", summary = "Change an entry; only the fields sent change")
    EntriesApi.ChangeResult update(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String idempotencyKey,
            @Valid @RequestBody EntriesApi.EntryPatch patch) {
        return entries.update(user.id(), id, patch, ChangeMeta.of(ChangeOrigin.FORM, key(idempotencyKey)));
    }

    @DeleteMapping("/entries/{id}")
    @Operation(
            operationId = "deleteEntry",
            summary = "Delete an entry; it can be restored",
            description = "With expectedVersion, an entry changed since that version is kept and the answer is 409"
                    + " CHANGED_ELSEWHERE (FR-SYNC-05).")
    EntriesApi.ChangeResult delete(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String idempotencyKey,
            @RequestParam(required = false) @Nullable Long expectedVersion) {
        return entries.delete(user.id(), id, expectedVersion, ChangeMeta.of(ChangeOrigin.FORM, key(idempotencyKey)));
    }

    @PostMapping("/entries/{id}/restore")
    @Operation(operationId = "restoreEntry", summary = "Bring back a deleted entry")
    EntriesApi.ChangeResult restore(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestHeader(value = IDEMPOTENCY, required = false) String idempotencyKey) {
        return entries.restore(user.id(), id, ChangeMeta.of(ChangeOrigin.FORM, key(idempotencyKey)));
    }

    private static String key(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String key = header.strip();
        if (key.length() > 100) {
            throw app.relentless.common.web.Problems.badRequest("Idempotency-Key is at most 100 characters.");
        }
        return key;
    }
}
