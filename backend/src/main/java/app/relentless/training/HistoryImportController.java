package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Loading past training from a file (FR-TRN-26). */
@RestController
@RequestMapping("/api/v1/training/history")
@Tag(name = "Training")
class HistoryImportController {

    private final HistoryImportService imports;

    HistoryImportController(HistoryImportService imports) {
        this.imports = imports;
    }

    @PostMapping("/import")
    @Operation(
            operationId = "importTrainingHistory",
            summary = "Load past blocks, sessions and sets from a file",
            description = "Matches the file's exercises to your library, adds finished blocks you don't have by"
                    + " name, and their sessions on the days they were done. With dryRun, says what it would add"
                    + " and writes nothing. Afterwards, ask for the coach's burn estimates with"
                    + " estimateSessionBurns.")
    HistoryImportApi.HistoryImportResult load(
            CurrentUser user,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @Valid @RequestBody HistoryImportApi.HistoryImportFile file) {
        return imports.load(user.id(), file, dryRun);
    }
}
