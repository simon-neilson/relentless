package app.relentless.context;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/context/sections")
@Tag(name = "Context", description = "What you've told your coach, in sections (FR-CTX-01 to FR-CTX-04)")
class ContextController {

    private final ContextService context;

    ContextController(ContextService context) {
        this.context = context;
    }

    @GetMapping
    @Operation(
            operationId = "getContextSections",
            summary = "Your context sections",
            description = "The first read creates an empty draft section for each default type.")
    ContextApi.SectionsResponse list(CurrentUser user) {
        return context.list(user.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createContextSection", summary = "Add a section of your own")
    ContextApi.Section create(CurrentUser user, @Valid @RequestBody ContextApi.CreateSectionRequest request) {
        return context.create(user.id(), request);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getContextSection", summary = "One context section")
    ContextApi.Section get(CurrentUser user, @PathVariable UUID id) {
        return context.get(user.id(), id);
    }

    @PatchMapping("/{id}")
    @Operation(
            operationId = "updateContextSection",
            summary = "Change a section",
            description = "Only the fields you send change, and the change becomes a new version. Answers 409 if the"
                    + " section is no longer at expectedVersion.")
    ContextApi.Section update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ContextApi.UpdateSectionRequest request) {
        return context.update(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "deleteContextSection",
            summary = "Delete a section of your own",
            description = "With its history. A default section can be archived instead, and answers 409 here.")
    void delete(CurrentUser user, @PathVariable UUID id) {
        context.delete(user.id(), id);
    }

    @GetMapping("/{id}/versions")
    @Operation(operationId = "getContextSectionVersions", summary = "A section's history, newest first")
    ContextApi.SectionVersionsResponse versions(CurrentUser user, @PathVariable UUID id) {
        return context.versions(user.id(), id);
    }

    @PostMapping("/{id}/versions/{version}/restore")
    @Operation(
            operationId = "restoreContextSectionVersion",
            summary = "Bring back an earlier version",
            description = "Its title, text, dates and task scope become a new version; the history is kept.")
    ContextApi.Section restore(CurrentUser user, @PathVariable UUID id, @PathVariable int version) {
        return context.restore(user.id(), id, version);
    }
}
