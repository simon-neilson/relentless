package app.relentless.calendar;

import app.relentless.calendar.CalendarFeedsApi.AddCalendarFeedRequest;
import app.relentless.calendar.CalendarFeedsApi.CalendarFeedsResponse;
import app.relentless.calendar.CalendarFeedsApi.ComingUpResponse;
import app.relentless.calendar.CalendarFeedsApi.HideComingUpRequest;
import app.relentless.calendar.CalendarFeedsApi.UpdateCalendarFeedRequest;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@Tag(name = "Calendar feeds", description = "Calendars you subscribe to, and what's coming up (SPEC FR-SRC-08)")
class CalendarFeedsController {

    private final CalendarFeedService service;

    CalendarFeedsController(CalendarFeedService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/calendar-feeds")
    @Operation(operationId = "getCalendarFeeds", summary = "Your calendar feeds")
    CalendarFeedsResponse list(CurrentUser user) {
        return service.list(user.id());
    }

    @PostMapping("/api/v1/calendar-feeds")
    @Operation(
            operationId = "addCalendarFeed",
            summary = "Subscribe to a calendar",
            description = "Reads the calendar straight away and saves it only once it reads. 422 says why it"
                    + " couldn't, in words for the person.")
    CalendarFeedsResponse add(CurrentUser user, @Valid @RequestBody AddCalendarFeedRequest body) {
        return service.add(user.id(), body);
    }

    @PutMapping("/api/v1/calendar-feeds/{id}")
    @Operation(operationId = "updateCalendarFeed", summary = "Change a calendar's name and choices")
    CalendarFeedsResponse update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody UpdateCalendarFeedRequest body) {
        return service.update(user.id(), id, body);
    }

    @PostMapping("/api/v1/calendar-feeds/{id}/read")
    @Operation(operationId = "readCalendarFeed", summary = "Read a calendar now")
    CalendarFeedsResponse read(CurrentUser user, @PathVariable UUID id) {
        return service.readNow(user.id(), id);
    }

    @DeleteMapping("/api/v1/calendar-feeds/{id}")
    @Operation(
            operationId = "removeCalendarFeed",
            summary = "Remove a calendar",
            description = "Forgets its link and everything it brought in.")
    CalendarFeedsResponse remove(CurrentUser user, @PathVariable UUID id) {
        return service.remove(user.id(), id);
    }

    @GetMapping("/api/v1/coming-up")
    @Operation(
            operationId = "getComingUp",
            summary = "What's coming up",
            description = "Items from your calendar feeds, from today, soonest first. A feed not read for a"
                    + " while is read first. Never sessions.")
    ComingUpResponse comingUp(CurrentUser user, @RequestParam(defaultValue = "7") @Min(1) @Max(60) int days) {
        return service.comingUp(user.id(), days);
    }

    @PutMapping("/api/v1/coming-up/{id}/hidden")
    @Operation(operationId = "hideComingUp", summary = "Hide an item, or show it again")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hide(CurrentUser user, @PathVariable UUID id, @RequestBody HideComingUpRequest body) {
        service.hide(user.id(), id, body.hidden());
    }
}
