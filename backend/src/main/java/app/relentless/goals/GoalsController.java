package app.relentless.goals;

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
@RequestMapping("/api/v1")
@Tag(name = "Goals", description = "Your goals and how each is going (SPEC §4.18)")
class GoalsController {

    private final GoalsService goals;
    private final TodayLayouts layouts;
    private final MilestoneService milestones;
    private final GoalLifecycle lifecycle;
    private final TodayChecks todayChecks;

    GoalsController(
            GoalsService goals,
            TodayLayouts layouts,
            MilestoneService milestones,
            GoalLifecycle lifecycle,
            TodayChecks todayChecks) {
        this.todayChecks = todayChecks;
        this.goals = goals;
        this.layouts = layouts;
        this.milestones = milestones;
        this.lifecycle = lifecycle;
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

    @GetMapping("/goals/{id}/page")
    @Operation(
            operationId = "getGoalPage",
            summary = "A goal's page: how it stands on a day, and what's moving with it",
            description = "The goal as GET /goals gives it, and the figures that tend to move a goal of its kind, each"
                    + " judged against your own last 8 weeks, worked out by code (FR-GOAL-16, FR-GOAL-17). Its chart"
                    + " is GET /trends on the goal's metric, or GET /goals/{id}/weeks for a weekly goal.")
    GoalsApi.GoalPage page(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return goals.page(user.id(), id, date);
    }

    @GetMapping("/goals/{id}/weeks")
    @Operation(
            operationId = "getGoalWeeks",
            summary = "A weekly goal's figure for each week of a window, for its chart",
            description = "Each week the window touches, oldest first, on your week-start day, with the week's"
                    + " figure as the goal judges it and whether it's the week under way (FR-GOAL-16). Empty for a"
                    + " goal that isn't weekly.")
    GoalsApi.GoalChartWeeks weeks(
            CurrentUser user,
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "last:30, range:2026-01-01..2026-02-14 or all") @RequestParam String window) {
        return goals.chartWeeks(user.id(), id, date, window);
    }

    @GetMapping("/today/checks")
    @Operation(
            operationId = "getTodayChecks",
            summary = "To check: what's waiting on your answer",
            description = "Things already recorded or already asked that wait on the person's answer, newest first:"
                    + " a goal reached or whose date passed, a milestone passed by, a draft to review, a question"
                    + " the coach asked in Log (FR-TRD-16). Each waiting fewer than today.checkDays days.")
    GoalsApi.TodayChecks checks(
            CurrentUser user, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return todayChecks.of(user.id(), date);
    }

    @GetMapping("/goals/past")
    @Operation(
            operationId = "getPastGoals",
            summary = "Past goals: every retired goal",
            description = "Most recently retired first, each as it stood on the day it was retired, with its"
                    + " milestones (FR-GOAL-22). Make one active again with its lifecycle's REACTIVATE.")
    GoalsApi.PastGoalsResponse past(CurrentUser user) {
        return goals.past(user.id());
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

    @PostMapping("/goals/milestones/plan")
    @Operation(
            operationId = "planMilestones",
            summary = "A plan of milestones for a long goal, not saved",
            description = "For a saved goal or a draft: one milestone about every few weeks on the straight line from"
                    + " today's figure to the target, worked out by code. An ongoing goal without a date gets paces"
                    + " to pick a date from instead (FR-GOAL-18).")
    GoalsApi.MilestonePlan planMilestones(CurrentUser user, @Valid @RequestBody GoalsApi.MilestonePlanRequest request) {
        return milestones.plan(user.id(), request);
    }

    @PutMapping("/goals/{id}/milestones")
    @Operation(
            operationId = "saveMilestones",
            summary = "Save a goal's milestones",
            description = "Replaces the goal's milestones, as a new version of the goal. The goal's own target is"
                    + " always the last, so leave it out. Giving an ongoing goal a date makes it a goal by that date."
                    + " Returns your goals as they now stand (FR-GOAL-18, FR-GOAL-23).")
    GoalsApi.GoalsResponse saveMilestones(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody GoalsApi.SaveMilestonesRequest request) {
        return milestones.save(user.id(), id, request);
    }

    @DeleteMapping("/goals/{id}/milestones")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "clearMilestones",
            summary = "Remove a goal's milestones",
            description = "The goal is judged on its whole line again (FR-GOAL-23).")
    void clearMilestones(CurrentUser user, @PathVariable UUID id) {
        milestones.clear(user.id(), id);
    }

    @PostMapping("/goals/{id}/lifecycle")
    @Operation(
            operationId = "answerGoal",
            summary = "Answer a goal at a turn in its life",
            description = "Keep, raise or retire a reached goal; move the date of one whose date passed, or keep it"
                    + " going without one; re-plan after a milestone was passed by; make a retired goal active again."
                    + " Each is a version of the goal. Returns your goals as they now stand (FR-GOAL-22).")
    GoalsApi.GoalsResponse answerGoal(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody GoalsApi.GoalLifecycleRequest request) {
        return lifecycle.answer(user.id(), id, request);
    }

    @GetMapping("/today/layout")
    @Operation(operationId = "getTodayLayout", summary = "Which of Today's standard cards show, in order (FR-GOAL-06)")
    GoalsApi.TodayLayout layout(CurrentUser user) {
        return layouts.get(user.id());
    }

    @PutMapping("/today/layout")
    @Operation(operationId = "putTodayLayout", summary = "Save which of Today's standard cards show, in order")
    GoalsApi.TodayLayout saveLayout(CurrentUser user, @Valid @RequestBody GoalsApi.TodayLayout layout) {
        return layouts.put(user.id(), layout);
    }
}
