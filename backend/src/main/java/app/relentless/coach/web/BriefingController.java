package app.relentless.coach.web;

import app.relentless.coach.CoachGuard;
import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStatus;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.coach.usage.BudgetService;
import app.relentless.coach.usage.UsageApi;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/briefings")
@Tag(name = "Coach", description = "Briefings, reviews and answers from your coach (SPEC §4.9)")
class BriefingController {

    private final CoachService coach;
    private final CoachStreams streams;
    private final CoachOutputStore store;
    private final CoachGuard guard;
    private final BudgetService budget;

    BriefingController(
            CoachService coach, CoachStreams streams, CoachOutputStore store, CoachGuard guard, BudgetService budget) {
        this.coach = coach;
        this.streams = streams;
        this.store = store;
        this.guard = guard;
        this.budget = budget;
    }

    @GetMapping("/today")
    @Operation(
            operationId = "getTodaysBriefing",
            summary = "Today's briefing",
            description = "The newest briefing for today in your timezone: ready, being written or failed. If there's"
                    + " none yet (briefing is null) and availability is AVAILABLE, the app asks for one with POST, so"
                    + " the briefing is written on the first open of the day (FR-COACH-01).")
    CoachApi.TodayBriefing today(CurrentUser user) {
        LocalDate today = coach.today(user.id());
        UsageApi.BudgetStatus status = budget.status(user.id());
        CoachApi.Availability availability = !guard.aiAllowed(user.id())
                ? CoachApi.Availability.AI_CONSENT_NEEDED
                : status.state() == UsageApi.BudgetState.PAUSED
                        ? CoachApi.Availability.BUDGET_PAUSED
                        : CoachApi.Availability.AVAILABLE;
        Optional<CoachApi.CoachOutput> newest = store.latest(user.id(), CoachTask.BRIEFING, today);
        // A failed attempt doesn't hide an earlier good briefing from the same day.
        Optional<CoachApi.CoachOutput> briefing = newest.isPresent()
                        && newest.get().status() == CoachOutputStatus.FAILED
                ? store.latestReady(user.id(), CoachTask.BRIEFING, today).or(() -> newest)
                : newest;
        return new CoachApi.TodayBriefing(today, briefing.orElse(null), availability, status);
    }

    @PostMapping(value = "/today", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "writeTodaysBriefing",
            summary = "Write today's briefing, streamed",
            description = "Server-Sent Events: phase, text (a delta), reset, then done (the CoachOutput) or error"
                    + " ({code, message}). If today's briefing is already written, only done is sent, unless"
                    + " regenerate is true. 403 AI_CONSENT_NEEDED, 429 BUDGET_PAUSED, 409 ALREADY_GENERATING.",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                                            schema = @Schema(type = "string"))))
    SseEmitter write(
            CurrentUser user,
            @Parameter(description = "Write a new one even if today's is ready (on demand, FR-COACH-01)")
                    @RequestParam(defaultValue = "false")
                    boolean regenerate) {
        LocalDate today = coach.today(user.id());
        if (!regenerate) {
            Optional<CoachApi.CoachOutput> ready = store.latestReady(user.id(), CoachTask.BRIEFING, today);
            if (ready.isPresent()) {
                return streams.finished(ready.get());
            }
        }
        return streams.stream(user.id(), CoachJob.briefing(today));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getBriefing", summary = "One briefing, by id")
    CoachApi.CoachOutput get(CurrentUser user, @PathVariable UUID id) {
        CoachApi.CoachOutput output = store.get(user.id(), id);
        if (output.task() != CoachTask.BRIEFING) {
            throw new ErrorResponseException(
                    HttpStatus.NOT_FOUND,
                    ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No such briefing"),
                    null);
        }
        return output;
    }
}
