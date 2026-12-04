package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Loading past training from a file (FR-TRN-26, FR-TRN-50). */
@RestController
@RequestMapping("/api/v1/training/history")
@Tag(name = "Training")
class HistoryImportController {

    /** The largest workout app export read: years of training are well under this. */
    static final int MAX_WORKOUT_CSV_BYTES = 10 * 1024 * 1024;

    private final HistoryImportService imports;
    private final WorkoutCsvImportService workoutCsv;

    HistoryImportController(HistoryImportService imports, WorkoutCsvImportService workoutCsv) {
        this.imports = imports;
        this.workoutCsv = workoutCsv;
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

    @PostMapping(path = "/workout-app", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            operationId = "importWorkoutAppCsv",
            summary = "Bring in sessions from another workout app's CSV export",
            description = "Reads the file's sessions, at the days and times they were done, and adds those that"
                    + " aren't here yet: one in Train that overlaps it or has most of its exercises, or one"
                    + " logged another way that day, is left out, so nothing counts twice. Exercises are matched"
                    + " to yours, then to the starter library, else added for you to review. With dryRun (the"
                    + " default), says what it would add and writes nothing. Up to 10 MB. Afterwards, ask for the"
                    + " coach's burn estimates with estimateSessionBurns.")
    WorkoutCsvImportApi.WorkoutCsvImportResult importWorkoutApp(
            CurrentUser user,
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @Parameter(description = "The unit the file's weights are in, when its columns don't say")
                    @RequestParam(name = "weightUnit", required = false)
                    WorkoutCsvImportApi.@Nullable WorkoutCsvWeightUnit weightUnit) {
        if (file.getSize() > MAX_WORKOUT_CSV_BYTES) {
            throw Problems.of(HttpStatus.CONTENT_TOO_LARGE, "A workout export can be at most 10 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The file couldn't be read.");
        }
        return workoutCsv.load(user.id(), content, weightUnit, dryRun);
    }
}
