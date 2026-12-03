package app.relentless.ownai;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai/own")
@Tag(name = "Own AI", description = "A person's own AI provider and key (SPEC §4.24)")
class OwnAiController {

    private final OwnAiService service;

    OwnAiController(OwnAiService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(
            operationId = "getOwnAi",
            summary = "Whether your own AI can be connected here, the providers, and your connection")
    OwnAiApi.Status status(CurrentUser user) {
        return service.status(user.id());
    }

    @PutMapping
    @Operation(
            operationId = "connectOwnAi",
            summary = "Connect your own AI, or change it",
            description = "Checks each model first (FR-OWN-03), then grants the OWN_AI consent for the provider"
                    + " named and saves. The key is stored encrypted and never returned; leave it out to keep the"
                    + " saved one. 422 with a reason when the provider refuses the key or a model; 404 while the"
                    + " feature is off.")
    OwnAiApi.ConnectionView connect(CurrentUser user, @Valid @RequestBody OwnAiApi.ConnectRequest request) {
        return service.connect(user.id(), request);
    }

    @PostMapping("/attempts/{attemptId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "cancelOwnAiAttempt",
            summary = "Cancel connecting your own AI while its check runs",
            description = "The attempt with this id won't save, however its check ends. 409 when it has"
                    + " already saved, so the app shows the connection and the person can disconnect it.")
    void cancel(CurrentUser user, @PathVariable UUID attemptId) {
        service.cancel(user.id(), attemptId);
    }

    @PostMapping("/check")
    @Operation(
            operationId = "recheckOwnAi",
            summary = "Check again what your own AI's models can do",
            description = "422 with a reason when the provider refuses the key or can't be reached.")
    OwnAiApi.ConnectionView recheck(CurrentUser user) {
        return service.recheck(user.id());
    }

    @PostMapping("/models")
    @Operation(
            operationId = "listOwnAiModels",
            summary = "The models a provider lists for a key",
            description = "Leave the key out to use the saved one. 422 with a reason when the provider refuses it.")
    OwnAiApi.ModelList models(CurrentUser user, @Valid @RequestBody OwnAiApi.ModelsRequest request) {
        return new OwnAiApi.ModelList(service.models(user.id(), request));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "disconnectOwnAi",
            summary = "Disconnect your own AI",
            description = "Erases the key at once and withdraws the OWN_AI consent. 404 while the feature is off.")
    void disconnect(CurrentUser user) {
        service.disconnect(user.id());
    }
}
