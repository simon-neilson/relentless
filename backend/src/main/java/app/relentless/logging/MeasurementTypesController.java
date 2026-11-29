package app.relentless.logging;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/measurement-types")
@Tag(name = "Measurement types", description = "What you measure, and exactly how (FR-MEAS-01, FR-MEAS-04, FR-MEAS-05)")
class MeasurementTypesController {

    private final MeasurementTypeService types;

    MeasurementTypesController(MeasurementTypeService types) {
        this.types = types;
    }

    @GetMapping
    @Operation(
            operationId = "getMeasurementTypes",
            summary = "Your measurement types",
            description = "The first read adds the seeded types, with definitions for you to confirm or edit.")
    MeasurementTypesApi.MeasurementTypesResponse list(CurrentUser user) {
        return types.list(user.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createMeasurementType", summary = "Add a measurement type of your own")
    MeasurementTypesApi.MeasurementTypeView create(
            CurrentUser user, @Valid @RequestBody MeasurementTypesApi.CreateTypeRequest request) {
        return types.create(user.id(), request);
    }

    @PatchMapping("/{id}")
    @Operation(
            operationId = "updateMeasurementType",
            summary = "Change, confirm or archive a type",
            description = "A changed definition starts a new version; values keep the version they were taken under.")
    MeasurementTypesApi.MeasurementTypeView update(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody MeasurementTypesApi.UpdateTypeRequest request) {
        return types.update(user.id(), id, request);
    }

    @GetMapping("/{id}/versions")
    @Operation(operationId = "getMeasurementTypeVersions", summary = "Every version of a type's definition")
    MeasurementTypesApi.DefinitionVersionsResponse versions(CurrentUser user, @PathVariable UUID id) {
        return types.versions(user.id(), id);
    }
}
