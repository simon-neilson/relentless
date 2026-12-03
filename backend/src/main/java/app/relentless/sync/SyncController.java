package app.relentless.sync;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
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
            description =
                    "Daily summaries from the phone's health hubs, never raw samples: the sleep that ended each day,"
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
        return ingest.ingest(user.id(), Hub.HEALTH_CONNECT, request);
    }

    @PostMapping("/healthkit")
    @Operation(
            operationId = "syncAppleHealth",
            summary = "Send a batch of Apple Health records",
            description = "As for Health Connect, with Apple Health's own ids and sync state (FR-DEV-11): a"
                    + " sample's UUID is its id. Where both hubs send the same day, each figure is the larger"
                    + " of the two (FR-DEV-12). Needs health-data consent.")
    SyncApi.SyncBatchResponse syncAppleHealth(CurrentUser user, @Valid @RequestBody SyncApi.SyncBatchRequest request) {
        return ingest.ingest(user.id(), Hub.APPLE_HEALTH, request);
    }

    @GetMapping("/status")
    @Operation(
            operationId = "getSyncStatus",
            summary = "Where syncing stands",
            description = "Each data type the hub reads, whether it's on, when it last synced and arrived,"
                    + " counts, errors and the changes token to read from next. Without a hub, the one synced"
                    + " most recently.")
    SyncApi.SyncStatus status(CurrentUser user, @RequestParam(required = false) @Nullable Hub hub) {
        return hub == null ? status.status(user.id()) : status.status(user.id(), hub);
    }

    @PatchMapping("/types/{key}")
    @Operation(operationId = "updateSyncType", summary = "Switch a data type on or off")
    SyncApi.SyncStatus updateType(
            CurrentUser user,
            @PathVariable String key,
            @RequestParam(defaultValue = "HEALTH_CONNECT") Hub hub,
            @RequestBody SyncApi.UpdateSyncTypeRequest request) {
        return status.updateType(user.id(), hub, key, request);
    }

    @PostMapping("/ignored")
    @Operation(
            operationId = "ignoreQuietTypes",
            summary = "Ignore quiet data types until they're back",
            description = "Stops warning about types that have stopped arriving (STALE), for example from a watch"
                    + " that isn't worn. Each stays ignored only until newer data of it arrives, then it's"
                    + " tracked as usual. Types that aren't stale are left as they are.")
    SyncApi.SyncStatus ignoreQuiet(
            CurrentUser user,
            @RequestParam(defaultValue = "HEALTH_CONNECT") Hub hub,
            @Valid @RequestBody SyncApi.IgnoreQuietTypesRequest request) {
        return status.ignoreQuiet(user.id(), hub, request);
    }

    @DeleteMapping("/ignored/{key}")
    @Operation(operationId = "stopIgnoringType", summary = "Warn about a quiet data type again")
    SyncApi.SyncStatus stopIgnoring(
            CurrentUser user, @PathVariable String key, @RequestParam(defaultValue = "HEALTH_CONNECT") Hub hub) {
        return status.stopIgnoring(user.id(), hub, key);
    }

    @DeleteMapping("/health-connect")
    @Operation(
            operationId = "disconnectHealthConnect",
            summary = "Disconnect Health Connect",
            description = "Forgets where syncing had got to. With deleteData=true, also deletes everything"
                    + " Health Connect brought in; measurements logged by hand are kept.")
    SyncApi.DisconnectResponse disconnect(CurrentUser user, @RequestParam(defaultValue = "false") boolean deleteData) {
        return disconnect.disconnect(user.id(), Hub.HEALTH_CONNECT, deleteData);
    }

    @DeleteMapping("/healthkit")
    @Operation(
            operationId = "disconnectAppleHealth",
            summary = "Disconnect Apple Health",
            description = "Forgets where Apple Health's syncing had got to; Health Connect is left as it is. With"
                    + " deleteData=true, also deletes everything Apple Health brought in; a day both hubs sent"
                    + " keeps Health Connect's figures, and measurements logged by hand are kept.")
    SyncApi.DisconnectResponse disconnectAppleHealth(
            CurrentUser user, @RequestParam(defaultValue = "false") boolean deleteData) {
        return disconnect.disconnect(user.id(), Hub.APPLE_HEALTH, deleteData);
    }
}
