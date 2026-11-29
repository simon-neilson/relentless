package app.relentless.context;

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
@RequestMapping("/api/v1/context/coverage")
@Tag(name = "Context")
class CoverageController {

    private final CoverageService coverage;

    CoverageController(CoverageService coverage) {
        this.coverage = coverage;
    }

    @GetMapping
    @Operation(
            operationId = "getContextCoverage",
            summary = "Your coverage checklists",
            description = "Each section's checklist with where every item stands, a coverage figure for the section,"
                    + " whether it is due for review, and the figure overall. A core item weighs twice a useful one,"
                    + " a partly covered item earns half, and items marked not relevant are left out.")
    CoverageApi.CoverageResponse coverage(CurrentUser user) {
        return coverage.coverage(user.id());
    }

    @PutMapping("/{sectionId}/items/{itemKey}")
    @Operation(
            operationId = "setCoverageItem",
            summary = "Set where a checklist item stands",
            description = "With an optional note. NOT_COVERED clears the status and the note.")
    CoverageApi.SectionCoverage setItem(
            CurrentUser user,
            @PathVariable UUID sectionId,
            @PathVariable String itemKey,
            @Valid @RequestBody CoverageApi.SetCoverageItemRequest request) {
        return coverage.setItem(user.id(), sectionId, itemKey, request);
    }

    @PostMapping("/{sectionId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "addCoverageItem", summary = "Add a checklist item of your own to a section")
    CoverageApi.SectionCoverage addItem(
            CurrentUser user,
            @PathVariable UUID sectionId,
            @Valid @RequestBody CoverageApi.AddCoverageItemRequest request) {
        return coverage.addItem(user.id(), sectionId, request);
    }

    @DeleteMapping("/{sectionId}/items/{itemKey}")
    @Operation(
            operationId = "removeCoverageItem",
            summary = "Remove a checklist item of your own",
            description = "With its status. A default item can be marked not relevant instead, and answers 409 here.")
    CoverageApi.SectionCoverage removeItem(
            CurrentUser user, @PathVariable UUID sectionId, @PathVariable String itemKey) {
        return coverage.removeItem(user.id(), sectionId, itemKey);
    }
}
