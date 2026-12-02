package app.relentless.stats.working;

import app.relentless.coach.CoachJob;
import app.relentless.coach.CoachService;
import app.relentless.coach.CoachTask;
import app.relentless.coach.output.CoachApi;
import app.relentless.coach.output.CoachOutputStatus;
import app.relentless.coach.output.CoachOutputStore;
import app.relentless.coach.web.CoachStreams;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Validated
@RequestMapping("/api/v1/stats/working")
@Tag(name = "Stats")
class WorkingController {

    private final WorkingSuggestionsService suggestions;
    private final CalculationCards cards;
    private final CoachService coach;
    private final CoachStreams streams;
    private final CoachOutputStore store;

    WorkingController(
            WorkingSuggestionsService suggestions,
            CalculationCards cards,
            CoachService coach,
            CoachStreams streams,
            CoachOutputStore store) {
        this.suggestions = suggestions;
        this.cards = cards;
        this.coach = coach;
        this.streams = streams;
        this.store = store;
    }

    @PostMapping(value = "/questions", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "askAboutWorking",
            summary = "Ask about one figure on a Show the working sheet, streamed",
            description = "Answered from the figure's working, its settings' ranges and its calculation card, so the"
                    + " coach never claims more than the calculation can do (FR-TRD-11). A setting change comes as a"
                    + " Preview button, never applied. Give followUpOf to carry on from an earlier answer about the"
                    + " same figure. Streams like POST /coach/questions.",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                                            schema = @Schema(type = "string"))))
    SseEmitter ask(CurrentUser user, @Valid @RequestBody WorkingApi.WorkingQuestionRequest request) {
        if (request.figure().equals("aggregate") || cards.find(request.figure()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No working sheet for " + request.figure());
        }
        UUID thread = null;
        if (request.followUpOf() != null) {
            CoachApi.CoachOutput earlier = store.get(user.id(), request.followUpOf());
            if (earlier.task() != CoachTask.WORKING_ASK || earlier.status() != CoachOutputStatus.READY) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such answer to follow up");
            }
            thread = earlier.subjectId() == null ? earlier.id() : earlier.subjectId();
        }
        LocalDate date = request.date() == null ? coach.today(user.id()) : request.date();
        return streams.stream(
                user.id(),
                CoachJob.workingQuestion(
                        request.figure(), date, request.question().strip(), thread, request.followUpOf()));
    }

    @GetMapping("/suggestions")
    @Operation(
            operationId = "getWorkingSuggestions",
            summary = "The coach's suggested setting changes for a Show the working figure",
            description = "Written when first asked for and kept until the figure's data, settings or day change"
                    + " (FR-TRD-10). Can take a few seconds when they're being written. Never applies anything.")
    WorkingApi.WorkingSuggestions get(
            CurrentUser user,
            @RequestParam String figure,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return suggestions.suggestions(user.id(), figure, date);
    }

    @PostMapping("/suggestions/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "dismissWorkingSuggestion",
            summary = "Not now: hide a suggestion until the figure's data or settings change")
    void dismiss(CurrentUser user, @Valid @RequestBody WorkingApi.DismissSuggestionRequest request) {
        suggestions.dismiss(user.id(), request.figure(), request.key(), request.value());
    }
}
