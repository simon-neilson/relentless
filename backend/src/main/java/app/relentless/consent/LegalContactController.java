package app.relentless.consent;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who runs Relentless and how to reach them, filled into the privacy notice (SPEC §9.1). */
@RestController
@RequestMapping("/api/v1/legal/contact")
@Tag(name = "Consents", description = "First-run and ongoing consent (FR-ACC-03, FR-DATA-04)")
class LegalContactController {

    private final OperatorProperties operator;

    LegalContactController(OperatorProperties operator) {
        this.operator = operator;
    }

    @GetMapping
    @Operation(
            operationId = "getLegalContact",
            summary = "Who runs Relentless and where privacy questions go",
            description = "Only for signed-in users. Either can be null when the server hasn't set it.")
    ConsentApi.LegalContactResponse get(CurrentUser user) {
        return new ConsentApi.LegalContactResponse(operator.name(), operator.privacyEmail());
    }
}
