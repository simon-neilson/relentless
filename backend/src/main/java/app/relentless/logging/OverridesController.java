package app.relentless.logging;

import app.relentless.common.web.CurrentUser;
import app.relentless.history.ChangeOrigin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Overrides", description = "Replace, top up or exclude device values (FR-HIST-04)")
class OverridesController {

    private final OverrideService overrides;

    OverridesController(OverrideService overrides) {
        this.overrides = overrides;
    }

    @GetMapping("/overrides")
    @Operation(operationId = "getOverrides", summary = "Overrides on days in a range")
    OverridesApi.OverridesResponse list(CurrentUser user, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return overrides.list(user.id(), from, to);
    }

    @PostMapping("/overrides")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createOverride",
            summary = "Override a device value",
            description = "Replace or top up a day's steps or active calories, or exclude a bad reading. Syncs never"
                    + " overwrite it.")
    OverridesApi.OverrideResult create(
            CurrentUser user,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody OverridesApi.OverrideRequest request) {
        return overrides.set(user.id(), request, ChangeMeta.of(ChangeOrigin.FORM, idempotencyKey));
    }

    @DeleteMapping("/overrides/{id}")
    @Operation(operationId = "deleteOverride", summary = "Remove an override, bringing the device value back")
    OverridesApi.OverrideResult delete(CurrentUser user, @PathVariable UUID id) {
        return overrides.remove(user.id(), id, ChangeMeta.of(ChangeOrigin.FORM));
    }

    @GetMapping("/effective")
    @Operation(
            operationId = "getEffectiveValues",
            summary = "Each day's steps and active calories after overrides",
            description = "The override if there is one, otherwise the device value, otherwise the logged value.")
    List<OverridesApi.EffectiveDay> effective(
            CurrentUser user, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        if (to.isBefore(from) || from.plusDays(366).isBefore(to)) {
            throw app.relentless.common.web.Problems.badRequest("A range runs forwards, for at most a year.");
        }
        return overrides.effective(user.id(), from, to);
    }
}
