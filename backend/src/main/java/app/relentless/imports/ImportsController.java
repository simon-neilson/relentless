package app.relentless.imports;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.imports.ImportsApi.ImportView;
import app.relentless.progress.ProgressTracker;
import app.relentless.training.ExerciseApi;
import app.relentless.training.ExerciseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Bulk back-load from CSV, XLSX and text files (FR-BACK-06). */
@RestController
@RequestMapping("/api/v1/imports")
@Tag(name = "Imports", description = "Bulk back-load from CSV, XLSX and text (FR-BACK-06)")
class ImportsController {

    private final ImportService imports;
    private final ImportRunner runner;
    private final ExerciseService exercises;
    private final ProgressTracker tracker;

    ImportsController(ImportService imports, ImportRunner runner, ExerciseService exercises, ProgressTracker tracker) {
        this.imports = imports;
        this.runner = runner;
        this.exercises = exercises;
        this.tracker = tracker;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            operationId = "uploadImport",
            summary = "Upload a CSV, XLSX or text file to import",
            description = "Up to 10 MB. The file is parsed in memory and only its rows are kept. The old Diet sheet"
                    + " is recognised from its headers. Uploading the same file again returns the same import,"
                    + " with the same 200, so a client needs only one success status. Pass ?progress= with a"
                    + " token of your own to follow it at GET /progress/{token}.")
    ImportView upload(
            CurrentUser user,
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "A token of your own, to follow the upload at GET /progress/{token}")
                    @RequestParam(name = "progress", required = false)
                    UUID progress) {
        if (file.getSize() > ImportService.MAX_BYTES) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A file can be at most 10 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The file couldn't be read.");
        }
        try (var followed = tracker.follow(user.id(), progress, ImportService.UPLOAD_STEPS)) {
            return imports.upload(user.id(), file.getOriginalFilename(), content, followed);
        }
    }

    @GetMapping
    @Operation(operationId = "getImports", summary = "Your imports, newest first")
    ImportsApi.ImportsResponse list(CurrentUser user) {
        return imports.list(user.id());
    }

    @GetMapping("/{id}")
    @Operation(
            operationId = "getImport",
            summary = "An import: its status, headers, a preview, the mapping, the cost estimate and its draft")
    ImportView get(CurrentUser user, @PathVariable UUID id) {
        return imports.get(user.id(), id);
    }

    @GetMapping("/{id}/rows")
    @Operation(
            operationId = "getImportRows",
            summary = "A sheet's rows, each with the source reference its draft items carry",
            description = "The mapped sheet unless ?sheet= names another. At most the first 5,000 rows.")
    ImportsApi.ImportSheetRows rows(
            CurrentUser user,
            @PathVariable UUID id,
            @Parameter(description = "The sheet, by name; the mapped sheet when left out")
                    @RequestParam(name = "sheet", required = false)
                    String sheet) {
        return imports.sheetRows(user.id(), id, sheet);
    }

    @PostMapping("/{id}/propose-mapping")
    @Operation(
            operationId = "proposeImportMapping",
            summary = "Ask Claude to propose a mapping",
            description = "Claude sees the headers and a sample of rows, marked as data. Check the mapping, then"
                    + " confirm or edit it.")
    ImportView proposeMapping(CurrentUser user, @PathVariable UUID id) {
        return runner.proposeMapping(user.id(), id);
    }

    @PostMapping("/{id}/mapping")
    @Operation(
            operationId = "setImportMapping",
            summary = "Confirm or edit the mapping, and choose how the days come in",
            description = "DAILY_TOTALS costs no AI. ITEMISED has Claude read the notes; the estimate shows what"
                    + " it would cost before you run it.")
    ImportView setMapping(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ImportsApi.MappingRequest request) {
        return imports.setMapping(user.id(), id, request);
    }

    @PostMapping("/{id}/run")
    @Operation(
            operationId = "runImport",
            summary = "Run the import into a draft",
            description = "Daily totals are ready at once: pass ?progress= with a token of your own to follow them at"
                    + " GET /progress/{token}. Itemising runs in the background: poll the import until it's READY,"
                    + " then review its draft day by day. Days already saved or waiting in a draft are left out.")
    ImportView run(
            CurrentUser user,
            @PathVariable UUID id,
            @Parameter(description = "A token of your own, to follow a daily-totals run at GET /progress/{token}")
                    @RequestParam(name = "progress", required = false)
                    UUID progress) {
        try (var followed = tracker.follow(user.id(), progress, ImportService.RUN_STEPS)) {
            return runner.run(user.id(), id, followed);
        }
    }

    @PostMapping("/{id}/gym-grid")
    @Operation(
            operationId = "importGymGrid",
            summary = "Add a gym grid's exercises to Train's exercise library",
            description = "The grid's sessions and exercise names go to Train's exercise import (FR-TRN-02). Names"
                    + " already in the library, by name or alias, are matched rather than added; new ones come with"
                    + " the coach's proposals for muscles, equipment and weight rule, to review in Train. Running it"
                    + " again adds nothing new. The sets themselves aren't imported.")
    ExerciseApi.ImportExercisesResponse gymGrid(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ImportsApi.GymGridRequest request) {
        // Train's import calls Claude outside any transaction, so this isn't one either.
        return exercises.importFromGrid(user.id(), imports.gymGrid(user.id(), id, request.sheet()));
    }
}
