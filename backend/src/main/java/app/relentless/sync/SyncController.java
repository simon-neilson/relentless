package app.relentless.sync;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sync")
@Tag(name = "Device sync")
class SyncController {

    private final SyncIngestService ingest;
    private final SyncStatusService status;
    private final SyncDisconnectService disconnect;

    private final DeviceSummaryService summaries;

    SyncController(
            SyncIngestService ingest,
            SyncStatusService status,
            SyncDisconnectService disconnect,
            DeviceSummaryService summaries) {
        this.ingest = ingest;
        this.status = status;
        this.disconnect = disconnect;
        this.summaries = summaries;
    }

    @GetMapping("/daily")
    @Operation(
            operationId = "getDeviceDailySummaries",
            summary = "Each day's sleep, heart rate and hourly steps",
            description = "Daily summaries from Health Connect, never raw samples: the sleep that ended each day,"
                    + " with its stages, the day's heart rate, and steps hour by hour. Days with none are left out."
                    + " At most a year.")
    SyncApi.DeviceDailySummaries daily(
            CurrentUser user, @RequestParam java.time.LocalDate from, @RequestParam java.time.LocalDate to) {
        return summaries.daily(user.id(), from, to);
    }

    @PostMapping("/health-connect")
    @Operation(
            operationId = "syncHealthConnect",
            summary = "Send a batch of Health Connect records",
            description = "Idempotent: every record is matched on its Health Connect id, unchanged records are"
                    + " skipped, changed ones update in place and deletions carry through. Needs health-data consent.")
    SyncApi.SyncBatchResponse sync(CurrentUser user, @Valid @RequestBody SyncApi.SyncBatchRequest request) {
        return ingest.ingest(user.id(), request);
    }

    @GetMapping("/status")
    @Operation(
            operationId = "getSyncStatus",
            summary = "Where syncing stands",
            description = "Each data type from the registry, whether it's on, when it last synced and arrived,"
                    + " counts, errors and the changes token to read from next.")
    SyncApi.SyncStatus status(CurrentUser user) {
        return status.status(user.id());
    }

    @PatchMapping("/types/{key}")
    @Operation(operationId = "updateSyncType", summary = "Switch a data type on or off")
    SyncApi.SyncStatus updateType(
            CurrentUser user, @PathVariable String key, @RequestBody SyncApi.UpdateSyncTypeRequest request) {
        return status.updateType(user.id(), key, request);
    }

    @PostMapping("/ignored")
    @Operation(
            operationId = "ignoreQuietTypes",
            summary = "Ignore quiet data types until they're back",
            description = "Stops warning about types that have stopped arriving (STALE), for example from a watch"
                    + " that isn't worn. Each stays ignored only until newer data of it arrives, then it's"
                    + " tracked as usual. Types that aren't stale are left as they are.")
    SyncApi.SyncStatus ignoreQuiet(CurrentUser user, @Valid @RequestBody SyncApi.IgnoreQuietTypesRequest request) {
        return status.ignoreQuiet(user.id(), request);
    }

    @DeleteMapping("/ignored/{key}")
    @Operation(operationId = "stopIgnoringType", summary = "Warn about a quiet data type again")
    SyncApi.SyncStatus stopIgnoring(CurrentUser user, @PathVariable String key) {
        return status.stopIgnoring(user.id(), key);
    }

    @DeleteMapping("/health-connect")
    @Operation(
            operationId = "disconnectHealthConnect",
            summary = "Disconnect Health Connect",
            description = "Forgets where syncing had got to. With deleteData=true, also deletes everything"
                    + " Health Connect brought in; measurements logged by hand are kept.")
    SyncApi.DisconnectResponse disconnect(CurrentUser user, @RequestParam(defaultValue = "false") boolean deleteData) {
        return disconnect.disconnect(user.id(), deleteData);
    }
}
