package app.relentless.sessions;

import app.relentless.common.web.CurrentUser;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoriesResponse;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryInput;
import app.relentless.sessions.SessionCategoriesApi.SessionProposalView;
import app.relentless.sessions.SessionCategoriesApi.SessionProposalsResponse;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeInput;
import app.relentless.sessions.SessionCategoriesApi.UpdateSessionCategoryRequest;
import app.relentless.sessions.SessionCategoriesApi.UpdateSessionTypeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/session-categories")
@Tag(name = "Session categories", description = "What kinds of sessions you record, as your own data (FR-TRN-39)")
class SessionCategoriesController {

    private final SessionRegistryService registry;
    private final SessionRegistryWrites writes;
    private final SessionProposals proposals;

    SessionCategoriesController(
            SessionRegistryService registry, SessionRegistryWrites writes, SessionProposals proposals) {
        this.registry = registry;
        this.writes = writes;
        this.proposals = proposals;
    }

    @GetMapping
    @Operation(
            operationId = "getSessionCategories",
            summary = "Your session categories and types",
            description = "Each category with its types and the metric names, labels and units of their"
                    + " figures. The first read copies the starter categories and types to you.")
    SessionCategoriesResponse list(CurrentUser user) {
        return registry.list(user.id());
    }

    @PostMapping
    @Operation(
            operationId = "createSessionCategory",
            summary = "Add a category",
            description = "Its key is made from its name and never changes. Answers with all your categories.")
    SessionCategoriesResponse createCategory(CurrentUser user, @Valid @RequestBody SessionCategoryInput body) {
        return registry.change(user.id(), id -> writes.createCategory(id, body));
    }

    @PatchMapping("/{categoryId}")
    @Operation(
            operationId = "updateSessionCategory",
            summary = "Rename, edit, archive or bring back a category",
            description = "Changes the fields that are present. An archived category keeps its history,"
                    + " and changing whether it burns energy works the affected days out again.")
    SessionCategoriesResponse updateCategory(
            CurrentUser user, @PathVariable UUID categoryId, @Valid @RequestBody UpdateSessionCategoryRequest body) {
        return registry.change(user.id(), id -> writes.updateCategory(id, categoryId, body));
    }

    @PostMapping("/{categoryId}/types")
    @Operation(
            operationId = "createSessionType",
            summary = "Add a session type to a category",
            description = "None of its other words may already mean another of your types (409).")
    SessionCategoriesResponse createType(
            CurrentUser user, @PathVariable UUID categoryId, @Valid @RequestBody SessionTypeInput body) {
        return registry.change(user.id(), id -> writes.createType(id, categoryId, body));
    }

    @PatchMapping("/types/{typeId}")
    @Operation(
            operationId = "updateSessionType",
            summary = "Rename, edit, move, archive or bring back a session type",
            description = "Changes the fields that are present. An archived type keeps its history.")
    SessionCategoriesResponse updateType(
            CurrentUser user, @PathVariable UUID typeId, @Valid @RequestBody UpdateSessionTypeRequest body) {
        return registry.change(user.id(), id -> writes.updateType(id, typeId, body));
    }

    @GetMapping("/proposals")
    @Operation(
            operationId = "getSessionProposals",
            summary = "Categories and types the coach proposed",
            description = "Those waiting for your answer. Nothing is saved until you accept one.")
    SessionProposalsResponse proposals(CurrentUser user) {
        return proposals.pending(user.id());
    }

    @PostMapping("/proposals/{proposalId}/accept")
    @Operation(
            operationId = "acceptSessionProposal",
            summary = "Accept a proposed category or type",
            description = "Adds it, and logs the session you said you did with it, if it carries one.")
    SessionProposalView accept(CurrentUser user, @PathVariable UUID proposalId) {
        return proposals.accept(user.id(), proposalId);
    }

    @PostMapping("/proposals/{proposalId}/reject")
    @Operation(
            operationId = "rejectSessionProposal",
            summary = "Reject a proposed category or type",
            description = "Nothing is saved.")
    SessionProposalView reject(CurrentUser user, @PathVariable UUID proposalId) {
        return proposals.reject(user.id(), proposalId);
    }
}
