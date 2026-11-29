package app.relentless.context.refresh;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/context/refresh")
@Tag(name = "Context")
class RefreshController {

    private final RefreshService refresh;

    RefreshController(RefreshService refresh) {
        this.refresh = refresh;
    }

    @GetMapping
    @Operation(
            operationId = "getRefreshSuggestions",
            summary = "Parts of your context worth bringing up to date",
            description = "Active sections past their review interval, goal dates that have passed, events that have"
                    + " ended and target dates that have gone by (FR-CTX-07).")
    RefreshApi.RefreshResponse suggestions(CurrentUser user) {
        return refresh.suggestions(user.id());
    }
}
