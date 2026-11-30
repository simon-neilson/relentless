package app.relentless.dataset;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.ZoneOffset;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Temporary testing tool (feedback item O3): save your profile data set to a file, and load one into
 * the account you're signed in to. Only there while {@code relentless.dataset.enabled} is true. To
 * remove it, see "Profile data set (temporary)" in backend/README.md.
 */
@RestController
@RequestMapping("/api/v1/me/dataset")
@ConditionalOnProperty(name = "relentless.dataset.enabled", havingValue = "true")
@Tag(
        name = "Profile data set",
        description = "Temporary testing tool: save your profile, context and interviews to a file, and load"
                + " one into this account")
class ProfileDataSetController {

    private final ProfileDataSetService dataSets;

    ProfileDataSetController(ProfileDataSetService dataSets) {
        this.dataSets = dataSets;
    }

    @PostMapping("/export")
    @Operation(
            operationId = "exportProfileDataSet",
            summary = "Save your profile, context sections and interviews as a versioned data set")
    ResponseEntity<ProfileDataSet> export(CurrentUser user) {
        ProfileDataSet set = dataSets.export(user.id());
        String filename = "relentless-dataset-"
                + set.exportedAt().atOffset(ZoneOffset.UTC).toLocalDate() + ".json";
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(filename)
                                .build()
                                .toString())
                .body(set);
    }

    @PostMapping("/import")
    @Operation(
            operationId = "importProfileDataSet",
            summary = "Load a saved data set into this account",
            description = "Takes a file of this format or an older one. Each section replaces the text of this"
                    + " account's section of the same type, as a new version. Loading the same file again changes"
                    + " nothing.")
    ProfileDataSet.DataSetImportResult load(
            CurrentUser user,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content = @Content(schema = @Schema(implementation = ProfileDataSet.class)))
                    @RequestBody
                    JsonNode file) {
        return dataSets.load(user.id(), file);
    }
}
