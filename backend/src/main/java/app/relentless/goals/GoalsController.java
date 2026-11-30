package app.relentless.goals;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Goals", description = "Your goals and how each is going (SPEC §4.18)")
class GoalsController {

    private final GoalsService goals;
    private final TodayLayouts layouts;

    GoalsController(GoalsService goals, TodayLayouts layouts) {
        this.goals = goals;
        this.layouts = layouts;
    }

    @GetMapping("/goals")
    @Operation(
            operationId = "getGoals",
            summary = "Your goals and how each is going on a day",
            description = "Every confirmed goal that applies on the date, in your order, with its figure for the"
                    + " period, its status and the 7 periods before (FR-GOAL-04).")
    GoalsApi.GoalsResponse progress(
            CurrentUser user, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return goals.progress(user.id(), date);
    }

    @PutMapping("/goals/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "placeGoals",
            summary = "Set your goals' order, and which show on Today",
            description = "The first listed comes first. Goals left out go after them (FR-GOAL-06).")
    void place(CurrentUser user, @Valid @RequestBody GoalsApi.PlaceGoalsRequest request) {
        goals.place(user.id(), request);
    }

    @PutMapping("/goals/{id}/ticks/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "tickHabit", summary = "Tick a habit goal off for a day (FR-GOAL-07)")
    void tick(
            CurrentUser user,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        goals.tick(user.id(), id, date, true);
    }

    @DeleteMapping("/goals/{id}/ticks/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "untickHabit", summary = "Untick a habit goal for a day")
    void untick(
            CurrentUser user,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        goals.tick(user.id(), id, date, false);
    }

    @GetMapping("/today/layout")
    @Operation(
            operationId = "getTodayLayout",
            summary = "Which of Today's standard cards show, in order (FR-GOAL-06)")
    GoalsApi.TodayLayout layout(CurrentUser user) {
        return layouts.get(user.id());
    }

    @PutMapping("/today/layout")
    @Operation(operationId = "putTodayLayout", summary = "Save which of Today's standard cards show, in order")
    GoalsApi.TodayLayout saveLayout(CurrentUser user, @Valid @RequestBody GoalsApi.TodayLayout layout) {
        return layouts.put(user.id(), layout);
    }
}
