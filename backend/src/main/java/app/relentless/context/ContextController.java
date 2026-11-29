package app.relentless.context;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/context/sections")
@Tag(name = "Context", description = "What you've told your coach, in sections (FR-CTX-01, FR-CTX-02)")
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

    @GetMapping("/{id}")
    @Operation(operationId = "getContextSection", summary = "One context section")
    ContextApi.Section get(CurrentUser user, @PathVariable UUID id) {
        return context.get(user.id(), id);
    }
}
