package app.relentless.reminders;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reminders")
@Tag(name = "Reminders", description = "Reminders of your own, and quiet hours (FR-NOT-03, FR-NOT-04)")
class RemindersController {

    private static final String DATE_HELP =
            "The phone's today, to say whether a reminder tied to a habit or a session is done that day";

    private final RemindersService reminders;

    RemindersController(RemindersService reminders) {
        this.reminders = reminders;
    }

    @GetMapping
    @Operation(
            operationId = "getReminders",
            summary = "Your reminders and quiet hours",
            description = "Reminders of your own in the order they were made, the quiet periods, and the most"
                    + " reminders there can be. The phone schedules them (FR-NOT-01).")
    RemindersApi.RemindersResponse get(
            CurrentUser user,
            @Parameter(description = DATE_HELP)
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return reminders.get(user.id(), date);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createReminder",
            summary = "Add a reminder of your own",
            description = "409 when you already have the most there can be (reminders.maxCustom).")
    RemindersApi.CustomReminder create(
            CurrentUser user,
            @Valid @RequestBody RemindersApi.CustomReminderRequest request,
            @Parameter(description = DATE_HELP)
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return reminders.create(user.id(), request, date);
    }

    @PutMapping("/{id}")
    @Operation(operationId = "updateReminder", summary = "Change a reminder of your own")
    RemindersApi.CustomReminder update(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody RemindersApi.CustomReminderRequest request,
            @Parameter(description = DATE_HELP)
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return reminders.update(user.id(), id, request, date);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteReminder", summary = "Remove a reminder of your own")
    void delete(CurrentUser user, @PathVariable UUID id) {
        reminders.delete(user.id(), id);
    }

    @PutMapping("/quiet-hours")
    @Operation(
            operationId = "putQuietHours",
            summary = "Set your quiet hours",
            description = "Replaces every quiet period. A reminder due in one is held until it ends (FR-NOT-04).")
    RemindersApi.QuietHoursResponse putQuietHours(
            CurrentUser user, @Valid @RequestBody RemindersApi.QuietHoursRequest request) {
        return reminders.putQuietHours(user.id(), request.periods());
    }
}
