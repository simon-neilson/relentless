package app.relentless.sources;

import app.relentless.common.web.CurrentUser;
import app.relentless.sources.SourcesApi.ConnectSourceRequest;
import app.relentless.sources.SourcesApi.DisconnectSourceResponse;
import app.relentless.sources.SourcesApi.SourceRecordsRequest;
import app.relentless.sources.SourcesApi.SourceRecordsResponse;
import app.relentless.sources.SourcesApi.SourcesResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sources")
@Tag(name = "Sources", description = "Where sessions come from without typing them (SPEC §4.21)")
class SourcesController {

    private final SourcesService sources;

    SourcesController(SourcesService sources) {
        this.sources = sources;
    }

    @GetMapping
    @Operation(
            operationId = "getSources",
            summary = "The sources you can connect",
            description = "Every source in the registry: what it reads and why, and your connection to it.")
    SourcesResponse list(CurrentUser user) {
        return sources.list(user.id());
    }

    @PutMapping("/{key}/connection")
    @Operation(
            operationId = "connectSource",
            summary = "Connect a source, or change its mapping",
            description = "Says which of your session types each of the source's labels becomes. Only the"
                    + " labels you name are ever read. Answers with every source.")
    SourcesResponse connect(CurrentUser user, @PathVariable String key, @Valid @RequestBody ConnectSourceRequest body) {
        return sources.connect(user.id(), key, body);
    }

    @PostMapping("/{key}/records")
    @Operation(
            operationId = "postSourceRecords",
            summary = "Send sessions a source on this phone recorded",
            description = "Each becomes a session of the type its label is mapped to, with its minutes and"
                    + " never a burn. A resend changes nothing; one that overlaps a Train session joins it.")
    SourceRecordsResponse record(
            CurrentUser user, @PathVariable String key, @Valid @RequestBody SourceRecordsRequest body) {
        return sources.record(user.id(), key, body);
    }

    @DeleteMapping("/{key}/connection")
    @Operation(
            operationId = "disconnectSource",
            summary = "Disconnect a source",
            description = "Stops reading it and forgets its token. With deleteData, what it brought in is"
                    + " deleted too; otherwise it's kept.")
    DisconnectSourceResponse disconnect(
            CurrentUser user, @PathVariable String key, @RequestParam(defaultValue = "false") boolean deleteData) {
        return sources.disconnect(user.id(), key, deleteData);
    }
}
