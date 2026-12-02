package app.relentless.reminders;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/reminders} (FR-NOT-03, FR-NOT-04). */
public final class RemindersApi {

    private RemindersApi() {}

    /** What a reminder of your own opens when it's tapped (FR-NOT-03). */
    public enum ReminderTie {
        /** A habit goal, in Log, ready to tick. Not sent on a day it's already ticked. */
        HABIT,
        /** A goal, on Today. */
        GOAL,
        /** A session of the block, in Train. Not sent on a day it's already done. */
        SESSION
    }

    /**
     * A reminder of your own (FR-NOT-03).
     *
     * @param name what it says, such as "Eye exercises"
     * @param days the days of the week it comes, Monday first
     * @param minuteOfDay when, in minutes after midnight on the phone's clock: 1080 is 6:00 pm
     * @param tie what tapping it opens; null for Today
     * @param tieId the habit, goal or session template it's tied to
     * @param tieName that habit's, goal's or session's name; null when it's tied to nothing, or what
     *     it was tied to has gone, when it opens Today
     * @param doneOnDate the habit is ticked, or the session done, on the date asked about, so that
     *     day's reminder isn't sent
     */
    public record CustomReminder(
            UUID id,
            String name,
            List<DayOfWeek> days,
            int minuteOfDay,
            @Schema(nullable = true) ReminderTie tie,
            @Schema(nullable = true) UUID tieId,
            @Schema(nullable = true) String tieName,
            boolean doneOnDate) {}

    /**
     * A new reminder, or the whole of a changed one.
     *
     * @param id made on the phone, so a retried create doesn't make two; leave out to have one made
     */
    public record CustomReminderRequest(
            @Schema(nullable = true) UUID id,
            @NotBlank @Size(max = 60) String name,
            @NotEmpty List<@NotNull DayOfWeek> days,
            @Min(0) @Max(1439) int minuteOfDay,
            @Schema(nullable = true) ReminderTie tie,
            @Schema(nullable = true) UUID tieId) {}

    /**
     * A period when no reminder arrives (FR-NOT-04). It starts at {@code startMinute} on each of its
     * days, and ends at {@code endMinute}: the next day when that's earlier, as overnight.
     */
    public record QuietPeriod(UUID id, List<DayOfWeek> days, int startMinute, int endMinute) {}

    public record QuietPeriodInput(
            @NotEmpty List<@NotNull DayOfWeek> days,
            @Min(0) @Max(1439) int startMinute,
            @Min(0) @Max(1439) int endMinute) {}

    /** Every quiet period, replacing those saved. */
    public record QuietHoursRequest(@NotNull @Size(max = 8) List<@Valid @NotNull QuietPeriodInput> periods) {}

    public record QuietHoursResponse(List<QuietPeriod> periods) {}

    /**
     * @param reminders yours, in the order they were made
     * @param quietHours the periods when none arrive
     * @param maxCustom the most reminders of your own ({@code reminders.maxCustom})
     */
    public record RemindersResponse(List<CustomReminder> reminders, List<QuietPeriod> quietHours, int maxCustom) {}
}
