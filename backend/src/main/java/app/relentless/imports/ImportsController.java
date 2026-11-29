package app.relentless.imports;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.imports.ImportsApi.ImportView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

    ImportsController(ImportService imports, ImportRunner runner) {
        this.imports = imports;
        this.runner = runner;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            operationId = "uploadImport",
            summary = "Upload a CSV, XLSX or text file to import",
            description = "Up to 10 MB. The file is parsed in memory and only its rows are kept. The old Diet sheet"
                    + " is recognised from its headers. Uploading the same file again returns the same import.",
            responses = {
                @ApiResponse(
                        responseCode = "201",
                        description = "A new import",
                        content = @Content(schema = @Schema(implementation = ImportView.class))),
                @ApiResponse(
                        responseCode = "200",
                        description = "The import made when the same file was uploaded before",
                        content = @Content(schema = @Schema(implementation = ImportView.class)))
            })
    ResponseEntity<ImportView> upload(CurrentUser user, @RequestPart("file") MultipartFile file) {
        if (file.getSize() > ImportService.MAX_BYTES) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A file can be at most 10 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The file couldn't be read.");
        }
        ImportService.Uploaded uploaded = imports.upload(user.id(), file.getOriginalFilename(), content);
        return ResponseEntity.status(uploaded.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(uploaded.view());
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
            description = "Daily totals are ready at once. Itemising runs in the background: poll the import until"
                    + " it's READY, then review its draft day by day. Days already saved or waiting in a draft"
                    + " are left out.")
    ImportView run(CurrentUser user, @PathVariable UUID id) {
        return runner.run(user.id(), id);
    }
}
