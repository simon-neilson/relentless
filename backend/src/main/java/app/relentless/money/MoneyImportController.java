package app.relentless.money;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.money.MoneyApi.MoneyImportRequest;
import app.relentless.money.MoneyApi.MoneyImportView;
import app.relentless.money.MoneyApi.MoneyImportsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Files from internet banking (FR-MON-06): read, reviewed as a draft, then saved with Undo. */
@RestController
@RequestMapping("/api/v1/money/imports")
@Tag(name = "Money", description = "Money accounts, records, categories and the month's figures (SPEC §4.25)")
class MoneyImportController {

    private final MoneyImportService imports;

    MoneyImportController(MoneyImportService imports) {
        this.imports = imports;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            operationId = "uploadMoneyImport",
            summary = "Read a bank file into a draft to review",
            description = "CSV, OFX, QFX or QIF from internet banking, up to 5 MB. A CSV's columns are matched by"
                    + " code, or from a file of the same shape before. The account is the one given, or matched"
                    + " from the file's own account number or where files of this shape went last time. Nothing"
                    + " is saved until the draft is.")
    MoneyImportView upload(
            CurrentUser user,
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "The account the records are for, if you know it")
                    @RequestParam(name = "accountId", required = false)
                    @Nullable
                    UUID accountId) {
        if (file.getSize() > MoneyImportService.MAX_BYTES) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A bank file can be at most 5 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The file couldn't be read.");
        }
        return imports.upload(user.id(), file.getOriginalFilename(), content, accountId);
    }

    @GetMapping
    @Operation(operationId = "getMoneyImports", summary = "Your bank files, newest first, without their records")
    MoneyImportsResponse list(CurrentUser user) {
        return imports.list(user.id());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getMoneyImport", summary = "A bank file: its counts, notes and records")
    MoneyImportView get(CurrentUser user, @PathVariable UUID id) {
        return imports.get(user.id(), id);
    }

    @PatchMapping("/{id}")
    @Operation(
            operationId = "patchMoneyImport",
            summary = "Choose a draft's account, or correct a CSV's mapping",
            description = "The counts and records are worked out again.")
    MoneyImportView update(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody MoneyImportRequest request) {
        return imports.update(user.id(), id, request);
    }

    @PostMapping("/{id}/commit")
    @Operation(
            operationId = "commitMoneyImport",
            summary = "Save a draft's new records",
            description = "One changeset, so Undo takes the whole file back, with its statement balance and the"
                    + " days the account is loaded to. Records already here aren't added again. A CSV's mapping is"
                    + " kept for the next file of the same shape.")
    MoneyImportView commit(CurrentUser user, @PathVariable UUID id) {
        return imports.commit(user.id(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteMoneyImport", summary = "Throw a draft away")
    void discard(CurrentUser user, @PathVariable UUID id) {
        imports.discard(user.id(), id);
    }
}
