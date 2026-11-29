package app.relentless.coach.web;

import app.relentless.coach.PostLogFeedback;
import app.relentless.coach.output.CoachApi;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/coach/feedback")
@Tag(name = "Coach")
class FeedbackController {

    private final PostLogFeedback feedback;

    FeedbackController(PostLogFeedback feedback) {
        this.feedback = feedback;
    }

    @PostMapping
    @Operation(
            operationId = "reactToLog",
            summary = "A short reaction to something just logged",
            description = "One to three sentences in your coach's voice (FR-COACH-02). 204 when there's nothing to say:"
                    + " feedback.postLog is off, AI is paused or not agreed to, or one is already being written.",
            responses = {
                @ApiResponse(responseCode = "200", description = "The reaction"),
                @ApiResponse(responseCode = "204", description = "No reaction")
            })
    ResponseEntity<CoachApi.CoachOutput> react(CurrentUser user, @Valid @RequestBody CoachApi.FeedbackRequest request) {
        return feedback.react(user.id(), request.logged().strip(), request.date())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
