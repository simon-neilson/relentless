package app.relentless.coach.web;

import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.sessions.SessionRegistry;
import app.relentless.training.WorkoutService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Validated
@RequestMapping("/api/v1/reviews")
@Tag(name = "Coach")
class ReviewsController {

    private static final List<CoachTask> REVIEWS = List.of(CoachTask.WEEKLY_REVIEW, CoachTask.SESSION_REVIEW);

    private final CoachService coach;
    private final CoachStreams streams;
    private final CoachOutputStore store;
    private final WorkoutService workouts;

    ReviewsController(CoachService coach, CoachStreams streams, CoachOutputStore store, WorkoutService workouts) {
        this.coach = coach;
        this.streams = streams;
        this.store = store;
        this.workouts = workouts;
    }

    @GetMapping
    @Operation(operationId = "getReviews", summary = "Your weekly and session reviews, newest first")
    CoachApi.CoachOutputsResponse list(
            CurrentUser user,
            @Parameter(description = "Only weekly_review or session_review") @RequestParam(required = false)
                    String task,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
            @Parameter(description = "Only the reviews of this gym session (FR-COACH-03)")
                    @RequestParam(required = false)
                    UUID sessionId) {
        List<CoachTask> tasks = task == null ? REVIEWS : List.of(review(task));
        if (sessionId != null) {
            return store.list(user.id(), tasks, sessionId, limit);
        }
        return store.list(user.id(), tasks, limit);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getReview", summary = "One review")
    CoachApi.CoachOutput get(CurrentUser user, @PathVariable UUID id) {
        CoachApi.CoachOutput output = store.get(user.id(), id);
        if (!REVIEWS.contains(output.task())) {
            throw notFound("No such review");
        }
        return output;
    }

    @PostMapping(value = "/weekly", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "writeWeeklyReview",
            summary = "Write a weekly review, streamed",
            description = "For the last full week by your week start, or the week from weekStart. It always embeds the"
                    + " body and energy chart (FR-COACH-04). Streams like POST /briefings/today; a review already"
                    + " written for the week is sent as just done, unless regenerate is true.",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                                            schema = @Schema(type = "string"))))
    SseEmitter writeWeekly(
            CurrentUser user,
            @Parameter(description = "The week's first day; the last full week if left out")
                    @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate weekStart,
            @RequestParam(defaultValue = "false") boolean regenerate) {
        LocalDate start = weekStart == null ? coach.lastWeekStart(user.id()) : weekStart;
        if (start.isAfter(coach.today(user.id()))) {
            throw new ErrorResponseException(
                    HttpStatus.BAD_REQUEST,
                    ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "That week hasn't started yet."),
                    null);
        }
        if (!regenerate) {
            Optional<CoachApi.CoachOutput> ready = store.latestReady(user.id(), CoachTask.WEEKLY_REVIEW, start);
            if (ready.isPresent()) {
                return streams.finished(ready.get());
            }
        }
        return streams.stream(user.id(), CoachJob.weeklyReview(start));
    }

    @PostMapping(value = "/sessions/{sessionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "writeSessionReview",
            summary = "Review a gym session, streamed",
            description = "For the session just finished (FR-COACH-03). Streams like POST /briefings/today; a review"
                    + " already written for the session is sent as just done, unless regenerate is true. 404 when"
                    + " the session isn't yours.",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                                            schema = @Schema(type = "string"))))
    SseEmitter writeSession(
            CurrentUser user, @PathVariable UUID sessionId, @RequestParam(defaultValue = "false") boolean regenerate) {
        // Only a session of their own: otherwise a review is paid for, and kept, about nothing.
        if (!workouts.exists(user.id(), sessionId)) {
            throw Problems.of(HttpStatus.NOT_FOUND, "No such session.");
        }
        if (!regenerate) {
            Optional<CoachApi.CoachOutput> ready = store.latestReadyFor(user.id(), CoachTask.SESSION_REVIEW, sessionId);
            if (ready.isPresent()) {
                return streams.finished(ready.get());
            }
        }
        Optional<SessionRegistry.Category> category = workouts.category(user.id(), sessionId);
        return streams.stream(
                user.id(),
                CoachJob.sessionReview(
                        sessionId,
                        coach.today(user.id()),
                        category.map(SessionRegistry.Category::name).orElse(null),
                        category.map(SessionRegistry.Category::coachBrief).orElse(null),
                        workouts.fromClinicianPlan(user.id(), sessionId)));
    }

    private static CoachTask review(String key) {
        try {
            CoachTask task = CoachTask.fromKey(key);
            if (REVIEWS.contains(task)) {
                return task;
            }
        } catch (IllegalArgumentException e) {
            // fall through
        }
        throw new ErrorResponseException(
                HttpStatus.BAD_REQUEST,
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "task is weekly_review or session_review."),
                null);
    }

    static ErrorResponseException notFound(String detail) {
        return new ErrorResponseException(
                HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, detail), null);
    }
}
