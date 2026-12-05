package app.relentless.logging;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Request and response shapes for days and entries (SPEC §8.5 Entries). */
public final class EntriesApi {

    static final int MAX_DESCRIPTION = 200;
    static final int MAX_ENTRIES = 100;

    private EntriesApi() {}

    /**
     * What a food or drink entry holds (FR-FOOD-01). Nutrients are for the amount eaten.
     *
     * @param mealSlot inferred from the time when left out (FR-FOOD-07)
     * @param alcoholStd standard drinks
     * @param foodItemId the library item it came from, if any
     */
    public record FoodFields(
            @Schema(nullable = true) MealSlot mealSlot,

            @Schema(nullable = true) @DecimalMin("0.01") @DecimalMax("1000000")
            BigDecimal quantity,

            @Schema(nullable = true) @Size(max = 30) String unit,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("20000")
            BigDecimal kcal,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal proteinG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal carbsG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fatG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal sugarG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2000")
            BigDecimal fibreG,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("100")
            BigDecimal alcoholStd,

            @Schema(nullable = true) UUID foodItemId) {}

    /**
     * What an activity entry holds (FR-ACT-02).
     *
     * @param type a key such as {@code walk}, {@code gym}, {@code golf} or {@code gardening}
     * @param activeKcal active calories, on top of resting burn
     * @param sessionTypeId the session type you picked (FR-TRN-39); left out, a session's type is found
     *     from its word, and an activity whose word is no type's stays plain activity
     */
    public record ActivityFields(
            @Schema(nullable = true) @Size(max = 40) String type,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("2880")
            BigDecimal durationMin,

            @Schema(nullable = true) @PositiveOrZero @Max(300_000)
            Integer steps,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("1000")
            BigDecimal distanceKm,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("20000")
            BigDecimal activeKcal,

            @Schema(nullable = true) UUID activityItemId,

            @Schema(nullable = true) UUID sessionTypeId) {

        /** An activity whose session type, if it is a session, is found from its word. */
        public ActivityFields(
                String type,
                BigDecimal durationMin,
                Integer steps,
                BigDecimal distanceKm,
                BigDecimal activeKcal,
                UUID activityItemId) {
            this(type, durationMin, steps, distanceKm, activeKcal, activityItemId, null);
        }
    }

    /**
     * What a measurement holds (FR-MEAS-02). Measurements are never estimated (FR-MEAS-03).
     *
     * @param typeKey the measurement type, such as {@code weight}
     * @param value the number, or the first of a pair (systolic)
     * @param value2 the second of a pair (diastolic)
     * @param text the value of a text type
     * @param unit the unit the value was given in, if not the type's own; it's converted
     */
    public record MeasurementFields(
            @Schema(nullable = true) @Size(max = 40) String typeKey,

            @Schema(nullable = true) @DecimalMin("-100000") @DecimalMax("100000")
            BigDecimal value,

            @Schema(nullable = true) @DecimalMin("-100000") @DecimalMax("100000")
            BigDecimal value2,

            @Schema(nullable = true) @Size(max = 2000) String text,
            @Schema(nullable = true) @Size(max = 20) String unit,
            @Schema(nullable = true) @Size(max = 500) String note) {}

    /**
     * One entry to log. Set the fields for its kind.
     *
     * @param occurredOn the day it happened; the current day (allowing for the cut-off hour) when left out
     * @param time the local time it happened, if known
     * @param provenance how the numbers were obtained; by default precise from a form, estimated from chat
     * @param confidence 0 to 1; a default for the provenance when left out
     * @param assumptions what was assumed to reach the numbers (FR-FOOD-03)
     */
    public record EntryInput(
            @NotNull EntryKind kind,
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,

            @Schema(nullable = true) @Size(max = MAX_DESCRIPTION)
            String description,

            @Schema(nullable = true) Provenance provenance,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("1")
            BigDecimal confidence,

            @Schema(nullable = true) @Size(max = 10) List<@NotBlank @Size(max = 200) String> assumptions,
            @Schema(nullable = true) @Valid FoodFields food,
            @Schema(nullable = true) @Valid ActivityFields activity,
            @Schema(nullable = true) @Valid MeasurementFields measurement) {}

    /** Entries saved together, as one changeset that can be undone (FR-HIST-01). */
    @Schema(name = "LogEntriesRequest")
    public record LogRequest(
            @NotEmpty @Size(max = MAX_ENTRIES) List<@Valid @NotNull EntryInput> entries,
            @Schema(nullable = true) @Size(max = 300) String description) {}

    /**
     * A change to an entry. Only fields that are present change; within {@code food}, {@code
     * activity} or {@code measurement} too.
     *
     * @param clearTime true to remove the time
     * @param expectedVersion the entry's {@code version} the change was made from; when it has
     *     moved on, the change is refused with 409 {@code CHANGED_ELSEWHERE} (FR-SYNC-05). Null
     *     doesn't check.
     */
    public record EntryPatch(
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            @Schema(nullable = true) Boolean clearTime,

            @Schema(nullable = true) @Size(min = 1, max = MAX_DESCRIPTION)
            String description,

            @Schema(nullable = true) Provenance provenance,

            @Schema(nullable = true) @DecimalMin("0") @DecimalMax("1")
            BigDecimal confidence,

            @Schema(nullable = true) @Size(max = 10) List<@NotBlank @Size(max = 200) String> assumptions,
            @Schema(nullable = true) @Valid FoodFields food,
            @Schema(nullable = true) @Valid ActivityFields activity,
            @Schema(nullable = true) @Valid MeasurementFields measurement,
            @Schema(nullable = true) @Nullable Long expectedVersion) {

        /** A change that doesn't check the entry's version. */
        public EntryPatch(
                LocalDate occurredOn,
                LocalTime time,
                Boolean clearTime,
                String description,
                Provenance provenance,
                BigDecimal confidence,
                List<String> assumptions,
                FoodFields food,
                ActivityFields activity,
                MeasurementFields measurement) {
            this(
                    occurredOn,
                    time,
                    clearTime,
                    description,
                    provenance,
                    confidence,
                    assumptions,
                    food,
                    activity,
                    measurement,
                    null);
        }
    }

    /**
     * A measurement as stored and shown.
     *
     * @param definitionVersion the version of the type's definition it was taken under (FR-MEAS-05)
     * @param entered the figure as typed, when it was typed in another unit than {@code unit}, such
     *     as a weigh-in in lb (FR-MEAS-02); null otherwise
     * @param enteredUnit that unit, such as {@code lb}; null with {@code entered}
     */
    public record MeasurementView(
            String typeKey,
            String label,
            String unit,
            ValueKind valueKind,
            @Schema(nullable = true) BigDecimal value,
            @Schema(nullable = true) BigDecimal value2,
            @Schema(nullable = true) String text,
            @Schema(nullable = true) String note,
            int definitionVersion,
            @Schema(nullable = true) BigDecimal entered,
            @Schema(nullable = true) String enteredUnit) {}

    /**
     * @param activeKcal null when its session burns no energy (FR-TRN-41)
     * @param sourceApp the app a synced record came from, where reported (FR-DEV-05)
     * @param sourceDevice the device it came from, where reported
     * @param session the session it is, by the person's categories and types; null when it isn't one
     */
    public record ActivityView(
            String type,
            @Schema(nullable = true) BigDecimal durationMin,
            @Schema(nullable = true) Integer steps,
            @Schema(nullable = true) BigDecimal distanceKm,
            @Schema(nullable = true) BigDecimal activeKcal,
            @Schema(nullable = true) UUID activityItemId,
            @Schema(nullable = true) String sourceApp,
            @Schema(nullable = true) String sourceDevice,
            @Schema(nullable = true) EntrySession session) {}

    /**
     * The session an activity is (FR-TRN-39, FR-TRN-41, NFR-UX-09).
     *
     * @param category the category's key
     * @param type the type's key
     * @param icon its category's icon (NFR-UX-09): a key from the app's icon set; an unknown one
     *     shows a neutral icon
     * @param burnsEnergy whether it added to the day's burn: calories out when it did, neutral when not
     * @param exercise whether its minutes are active minutes and its burn a workout's
     */
    public record EntrySession(
            String category,
            String categoryName,
            String type,
            String typeName,
            String icon,
            boolean burnsEnergy,
            boolean exercise) {}

    /**
     * One entry in a day. The field for its kind is set; the others are null.
     *
     * @param provenance null for measurements, which are always measured
     * @param confidence null for measurements
     * @param excluded an override leaves it out of charts and the engine (FR-HIST-04)
     * @param version moves on with every change; send it back as {@code expectedVersion} on an
     *     edit or delete (FR-SYNC-05)
     */
    public record Entry(
            UUID id,
            EntryKind kind,
            LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            String description,
            EntrySource source,
            @Schema(nullable = true) Provenance provenance,
            @Schema(nullable = true) BigDecimal confidence,
            List<String> assumptions,
            boolean deleted,
            boolean excluded,
            Instant createdAt,
            @Schema(nullable = true) FoodFields food,
            @Schema(nullable = true) ActivityView activity,
            @Schema(nullable = true) MeasurementView measurement,
            @Schema(nullable = true) Long version) {

        /** An entry without its version. */
        public Entry(
                UUID id,
                EntryKind kind,
                LocalDate occurredOn,
                LocalTime time,
                String description,
                EntrySource source,
                Provenance provenance,
                BigDecimal confidence,
                List<String> assumptions,
                boolean deleted,
                boolean excluded,
                Instant createdAt,
                FoodFields food,
                ActivityView activity,
                MeasurementView measurement) {
            this(
                    id,
                    kind,
                    occurredOn,
                    time,
                    description,
                    source,
                    provenance,
                    confidence,
                    assumptions,
                    deleted,
                    excluded,
                    createdAt,
                    food,
                    activity,
                    measurement,
                    null);
        }
    }

    /**
     * The result of a change.
     *
     * @param changesetId undo it with {@code POST /changesets/{id}/undo}
     * @param undoSeconds how long the app offers Undo on its toast ({@code undo.seconds})
     */
    @Schema(name = "EntryChangeResult")
    public record ChangeResult(UUID changesetId, List<Entry> entries, int undoSeconds) {}

    public record EntriesResponse(List<Entry> entries) {}

    /**
     * Sums of a day's entries. Energy balance and other derived figures come from the engine.
     *
     * @param activeKcal active calories as logged, before device data and overrides
     */
    public record DayTotals(
            BigDecimal kcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd,
            BigDecimal activeKcal,
            int steps,
            int foodCount,
            int activityCount,
            int measurementCount) {}

    /**
     * A day and everything logged on it.
     *
     * @param closedAt when it closed; for a day that closes on its own, when it did or will
     * @param autoClosed it closed on its own after the cut-off hour, not because you closed it
     */
    public record DayView(
            LocalDate date,
            DayStatus status,
            @Schema(nullable = true) Instant closedAt,
            boolean autoClosed,
            DayTotals totals,
            List<Entry> entries) {}

    /** @param days one per date in the range, oldest first */
    public record DaysResponse(List<DaySummary> days) {}

    /**
     * @param days unlogged days, newest first
     * @param windowDays how far back it looked ({@code gaps.promptWindowDays})
     */
    public record GapsResponse(List<LocalDate> days, int windowDays) {}

    public record DaySummary(LocalDate date, DayStatus status, BigDecimal kcal, int entryCount) {}
}
