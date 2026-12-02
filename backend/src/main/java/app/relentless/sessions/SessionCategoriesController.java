package app.relentless.sessions;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/session-categories")
@Tag(name = "Session categories", description = "What kinds of sessions you record, as your own data (FR-TRN-39)")
class SessionCategoriesController {

    private final SessionRegistryService registry;

    SessionCategoriesController(SessionRegistryService registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(
            operationId = "getSessionCategories",
            summary = "Your session categories and types",
            description = "Each category with its types and the metric names, labels and units of their"
                    + " figures. The first read copies the starter categories and types to you.")
    SessionCategoriesApi.SessionCategoriesResponse list(CurrentUser user) {
        return registry.list(user.id());
    }
}
