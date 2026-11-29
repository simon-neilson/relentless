package app.relentless.consent;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/consents")
@Tag(name = "Consents", description = "First-run and ongoing consent (FR-ACC-03, FR-DATA-04)")
class ConsentController {

    private final ConsentService consents;

    ConsentController(ConsentService consents) {
        this.consents = consents;
    }

    @GetMapping
    @Operation(operationId = "getConsents", summary = "Your consents and whether each is current")
    ConsentApi.ConsentsResponse get(CurrentUser user) {
        return consents.get(user.id());
    }

    @PostMapping
    @Operation(
            summary = "Grant or withdraw consents",
            description = "Granting needs the current document version. Only health data and AI processing"
                    + " can be withdrawn.")
    ConsentApi.ConsentsResponse record(CurrentUser user, @Valid @RequestBody ConsentApi.RecordConsentsRequest request) {
        return consents.record(user.id(), request.decisions());
    }
}
