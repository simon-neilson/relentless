package app.relentless.stats.calc;

import app.relentless.common.web.CurrentUser;
import app.relentless.stats.WorkingUnits;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/calc-profiles")
@Tag(name = "Calculations", description = "Tuning the engine: settings, preview and parameter sets (SPEC §5.8)")
class CalcProfileController {

    private final CalcProfileService profiles;
    private final WorkingUnits units;

    CalcProfileController(CalcProfileService profiles, WorkingUnits units) {
        this.profiles = profiles;
        this.units = units;
    }

    @GetMapping
    @Operation(
            operationId = "getCalcProfiles",
            summary = "The engine settings with descriptions, the set in effect, the defaults and earlier sets")
    CalcProfileApi.ProfilesResponse list(CurrentUser user) {
        return profiles.list(user.id());
    }

    @PostMapping
    @Operation(
            operationId = "saveCalcProfile",
            summary = "Change engine settings and record the new parameter set",
            description = "changes is keyed by setting; null resets one to its default.")
    CalcProfileApi.Profile save(CurrentUser user, @Valid @RequestBody CalcProfileApi.SaveRequest request) {
        return profiles.save(user.id(), request);
    }

    @PostMapping("/{id}/apply")
    @Operation(operationId = "applyCalcProfile", summary = "Switch back to an earlier parameter set")
    CalcProfileApi.Profile apply(CurrentUser user, @PathVariable UUID id) {
        return profiles.apply(user.id(), id);
    }

    @PostMapping("/preview")
    @Operation(
            operationId = "previewCalcProfile",
            summary = "The body and energy chart with the settings in effect and with changes, side by side")
    CalcProfileApi.PreviewResponse preview(
            CurrentUser user, @Valid @RequestBody CalcProfileApi.PreviewRequest request) {
        // The working's weights in the person's body-weight unit (FR-MEAS-02).
        return units.in(user.id(), () -> profiles.preview(user.id(), request));
    }
}
