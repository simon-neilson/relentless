package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The block grid and reports. Each report kind has its own path, so each has its own typed response
 * in the generated client (SPEC §8.5 groups them as {@code /training/reports?by=…}).
 */
@RestController
@RequestMapping("/api/v1/training")
@Tag(name = "Training")
class ReportController {

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/block-grid")
    @Operation(
            operationId = "getBlockGrid",
            summary = "The block grid: weeks across, sessions and exercises down",
            description = "For the block given, else the active one, else the latest.")
    ReportApi.BlockGrid blockGrid(CurrentUser user, @RequestParam(required = false) UUID blockId) {
        return reports.blockGrid(user.id(), blockId);
    }

    @GetMapping("/reports/exercises")
    @Operation(
            operationId = "getExerciseSummaries",
            summary = "Each exercise done: sessions, sets, first and last day, best set last time, heaviest",
            description = "Latest first. Only exercises with a set in a finished session (FR-TRN-47).")
    ReportApi.ExerciseSummaries exerciseSummaries(CurrentUser user) {
        return reports.exerciseSummaries(user.id());
    }

    @GetMapping("/reports/exercises/{exerciseId}")
    @Operation(
            operationId = "getExerciseReport",
            summary = "An exercise over time: weight, estimated one-rep max, volume, best sets, records, stalls")
    ReportApi.ExerciseReport exercise(
            CurrentUser user,
            @PathVariable UUID exerciseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.exercise(user.id(), exerciseId, from, to);
    }

    @GetMapping("/reports/muscles")
    @Operation(
            operationId = "getMuscleReport",
            summary = "Weekly sets and volume by muscle or group, with body-map shading",
            description =
                    "by=muscle or group. Primary muscles count fully; secondary at training.secondaryMuscleWeight.")
    ReportApi.MuscleReport muscles(
            CurrentUser user,
            @RequestParam(defaultValue = "muscle") String by,
            @RequestParam(defaultValue = "4") int weeks,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate until) {
        return reports.muscles(user.id(), "group".equals(by), weeks, until);
    }

    @GetMapping("/reports/sessions")
    @Operation(
            operationId = "getSessionReport",
            summary = "Each session's volume across the weeks, block against block, sessions done and stalls",
            description =
                    "stallWeeks is how many weeks without improvement count as a stall, from your Training context.")
    ReportApi.SessionReport sessions(
            CurrentUser user,
            @RequestParam(required = false) UUID blockId,
            @RequestParam(defaultValue = "3") int stallWeeks) {
        return reports.sessions(user.id(), blockId, Math.max(1, stallWeeks));
    }
}
