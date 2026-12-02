package app.relentless.imports;

import app.relentless.logging.Provenance;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/imports} (FR-BACK-06). */
public final class ImportsApi {

    private ImportsApi() {}

    /**
     * A column holding a measurement.
     *
     * @param typeKey a measurement type, such as {@code weight} or {@code waist}
     * @param unit the unit the column is in, if not the type's own (such as {@code lb}); it's converted
     */
    public record MeasurementColumn(
            @NotBlank @Size(max = 200) String column,

            @NotBlank @Size(max = 40) String typeKey,

            @Schema(nullable = true) @Size(max = 20) String unit) {}

    /**
     * A column whose mark means an activity happened that day, such as the Diet sheet's Workout.
     *
     * @param type the activity's type, such as {@code workout}
     */
    public record ActivityColumn(
            @NotBlank @Size(max = 200) String column,

            @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,39}")
            String type) {}

    /**
     * Which column is which. Columns are named by their header, exactly as in {@code headers}.
     *
     * @param sheet the sheet to import, for a workbook; the one shown when left out
     * @param dateFormat the date column's format, such as {@code d/M/yyyy}; read day-first when left out
     * @param alcohol a column of alcohol marks or standard drinks
     * @param alcoholAs what the alcohol column holds; a mark when left out
     * @param notes the column of the day's notes, kept with the daily total or itemised by Claude
     * @param provenance how the sheet's numbers were obtained; precise when left out
     * @param carbsExcludeSugar the carbs column leaves sugar out, as the old Diet sheet does, so sugar
     *     is added to it: carbs here include sugar; no when left out
     */
    public record ImportMapping(
            @Schema(nullable = true) @Size(max = 200) String sheet,

            @NotBlank @Size(max = 200) String dateColumn,

            @Schema(nullable = true) @Size(max = 40) String dateFormat,

            @Schema(nullable = true) @Size(max = 200) String kcal,
            @Schema(nullable = true) @Size(max = 200) String proteinG,
            @Schema(nullable = true) @Size(max = 200) String carbsG,
            @Schema(nullable = true) @Size(max = 200) String fatG,
            @Schema(nullable = true) @Size(max = 200) String sugarG,
            @Schema(nullable = true) @Size(max = 200) String fibreG,
            @Schema(nullable = true) @Size(max = 200) String alcohol,
            @Schema(nullable = true) AlcoholMeasure alcoholAs,
            @Schema(nullable = true) @Size(max = 200) String notes,
            @Schema(nullable = true) @Size(max = 20) List<@Valid @NotNull MeasurementColumn> measurements,
            @Schema(nullable = true) @Size(max = 20) List<@Valid @NotNull ActivityColumn> activities,
            @Schema(nullable = true) Provenance provenance,
            @Schema(nullable = true) Boolean carbsExcludeSugar) {}

    /** Confirms or edits the mapping, and chooses how the days come in. */
    public record MappingRequest(
            @NotNull @Valid ImportMapping mapping, @NotNull ImportMode mode) {}

    /** A session in a gym-block grid, and the exercises named under it. */
    public record GridSession(String name, List<String> exercises) {}

    /**
     * A sheet in the file.
     *
     * @param gymGrid it looks like a gym-block grid: it isn't logged, but its exercises can start Train's
     *     exercise library ({@code POST /imports/{id}/gym-grid})
     * @param sessions for a gym grid, its sessions and their exercise names; empty for any other sheet
     */
    public record SheetView(String name, List<String> headers, int rows, boolean gymGrid, List<GridSession> sessions) {

        public SheetView {
            sessions = sessions == null ? List.of() : List.copyOf(sessions);
        }
    }

    /** @param sheet the gym grid's sheet, by name */
    public record GymGridRequest(@NotBlank @Size(max = 200) String sheet) {}

    /**
     * What itemising the notes by Claude would cost, shown before it runs (FR-BACK-06). Daily
     * totals cost nothing. Tokens are estimated at about four characters each.
     *
     * @param days the days that would be itemised: those with notes not already imported
     */
    public record Estimate(String model, int days, long inputTokens, long outputTokens, BigDecimal costAud) {}

    /** @param daysTotal days to itemise; daysDone so far */
    public record Progress(int daysTotal, int daysDone) {}

    /**
     * An import.
     *
     * @param sheet the sheet being imported
     * @param headers that sheet's headers
     * @param preview its first 20 rows
     * @param rows how many rows it has
     * @param draftId the draft to review, once it's ready
     * @param notes things to know, such as a gym grid left for Train or rows without a date
     */
    public record ImportView(
            UUID id,
            String fileName,
            ImportKind kind,
            ImportStatus status,
            List<SheetView> sheets,
            @Schema(nullable = true) String sheet,
            List<String> headers,
            List<List<String>> preview,
            int rows,
            @Schema(nullable = true) ImportMapping mapping,
            @Schema(nullable = true) MappingSource mappingSource,
            @Schema(nullable = true) ImportMode mode,
            @Schema(nullable = true) UUID draftId,
            @Schema(nullable = true) Estimate estimate,
            Progress progress,
            List<String> notes,
            @Schema(nullable = true) String error,
            Instant createdAt,
            Instant updatedAt) {}

    public record ImportSummary(
            UUID id,
            String fileName,
            ImportKind kind,
            ImportStatus status,
            @Schema(nullable = true) UUID draftId,
            Instant createdAt) {}

    public record ImportsResponse(List<ImportSummary> imports) {}

    /**
     * One sheet of an import, row by row, to show beside its draft (FR-WEB-09). Each draft item made
     * from a row carries that row's {@code sourceRef}, so the two can be matched.
     *
     * @param sheet the sheet's name
     * @param headers its headers
     * @param rows its rows in the file's order, at most the first 5,000
     * @param more the sheet has more rows than are returned
     */
    public record ImportSheetRows(String sheet, List<String> headers, List<ImportSheetRow> rows, boolean more) {}

    /**
     * @param number the row's number in the sheet, counting from 1 after the headers
     * @param cells its cells, in header order
     * @param sourceRef the source reference of the draft items made from it; null on a sheet that
     *     isn't mapped, or when its date can't be read
     */
    public record ImportSheetRow(
            int number,
            List<String> cells,
            @Schema(nullable = true) String sourceRef) {}
}
