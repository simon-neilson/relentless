package app.relentless.coach.web;

import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStatus;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Validated
@RequestMapping("/api/v1/coach/questions")
@Tag(name = "Coach")
class QuestionsController {

    private final CoachService coach;
    private final CoachStreams streams;
    private final CoachOutputStore store;

    QuestionsController(CoachService coach, CoachStreams streams, CoachOutputStore store) {
        this.coach = coach;
        this.streams = streams;
        this.store = store;
    }

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "askCoach",
            summary = "Ask the coach anything, streamed",
            description = "Answered from your own data and context (FR-COACH-05). Give followUpOf to carry on from an"
                    + " earlier answer. Streams like POST /briefings/today.",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                                            schema = @Schema(type = "string"))))
    SseEmitter ask(CurrentUser user, @Valid @RequestBody CoachApi.QuestionRequest request) {
        UUID thread = null;
        if (request.followUpOf() != null) {
            CoachApi.CoachOutput earlier = store.get(user.id(), request.followUpOf());
            if (earlier.task() != CoachTask.ASK || earlier.status() != CoachOutputStatus.READY) {
                throw ReviewsController.notFound("No such answer to follow up");
            }
            thread = earlier.subjectId() == null ? earlier.id() : earlier.subjectId();
        }
        return streams.stream(
                user.id(),
                CoachJob.question(request.question().strip(), coach.today(user.id()), thread, request.followUpOf()));
    }

    @GetMapping
    @Operation(operationId = "getQuestions", summary = "Your questions and the coach's answers, newest first")
    CoachApi.CoachOutputsResponse list(
            CurrentUser user, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return store.list(user.id(), List.of(CoachTask.ASK), limit);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getAnswer", summary = "One answer, with its question")
    CoachApi.CoachOutput get(CurrentUser user, @PathVariable UUID id) {
        CoachApi.CoachOutput output = store.get(user.id(), id);
        if (output.task() != CoachTask.ASK) {
            throw ReviewsController.notFound("No such answer");
        }
        return output;
    }
}
