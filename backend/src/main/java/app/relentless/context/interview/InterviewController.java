package app.relentless.context.interview;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/context")
@Tag(name = "Interview", description = "The guided context interview (FR-INT-02 to FR-INT-09)")
class InterviewController {

    private final InterviewService interviews;

    InterviewController(InterviewService interviews) {
        this.interviews = interviews;
    }

    @PostMapping("/sections/{sectionId}/interview")
    @Operation(
            operationId = "startInterview",
            summary = "Start, or carry on with, the interview of a section",
            description = "With itemKey, only that checklist item is interviewed (FR-INT-09). If an interview of the"
                    + " same section and item is open, it carries on; any other open one for the section is set"
                    + " aside. Asks the coach for the first question, which takes a few seconds.")
    InterviewApi.InterviewView start(
            CurrentUser user,
            @PathVariable UUID sectionId,
            @Valid @RequestBody(required = false) InterviewApi.StartInterviewRequest request) {
        return interviews.start(user.id(), sectionId, request == null ? null : request.itemKey());
    }

    @GetMapping("/interviews")
    @Operation(operationId = "getOpenInterviews", summary = "Interviews you can resume")
    InterviewApi.InterviewsResponse open(CurrentUser user) {
        return interviews.open(user.id());
    }

    @GetMapping("/interviews/{id}")
    @Operation(operationId = "getInterview", summary = "An interview and where it's got to")
    InterviewApi.InterviewView get(CurrentUser user, @PathVariable UUID id) {
        return interviews.get(user.id(), id);
    }

    @PostMapping("/interviews/{id}/answer")
    @Operation(
            operationId = "answerInterview",
            summary = "Answer the pending question",
            description = "Coverage updates as you go, and the next question comes back. Answers 409 if the question"
                    + " has moved on.")
    InterviewApi.InterviewView answer(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody InterviewApi.AnswerRequest request) {
        return interviews.answer(user.id(), id, request);
    }

    @PostMapping("/interviews/{id}/control")
    @Operation(
            operationId = "controlInterview",
            summary = "Skip, Not relevant, That's enough, Back, Pause or Resume",
            description = "Always available (FR-INT-04). Skip, Not relevant and That's enough need the pending"
                    + " question's id, and ask the coach for the next question.")
    InterviewApi.InterviewView control(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody InterviewApi.ControlRequest request) {
        return interviews.control(user.id(), id, request);
    }

    @PostMapping("/interviews/{id}/finish")
    @Operation(
            operationId = "finishInterview",
            summary = "Draft the section from the interview",
            description = "The draft, what's covered and what's missing, and proposed targets come back for you to"
                    + " edit and approve (FR-INT-06). Nothing changes in the section yet.")
    InterviewApi.InterviewView finish(CurrentUser user, @PathVariable UUID id) {
        return interviews.finish(user.id(), id);
    }

    @PostMapping("/interviews/{id}/approve")
    @Operation(
            operationId = "approveInterview",
            summary = "Save your edited draft as the section's text",
            description = "As a new version. The targets you kept are added as proposals to confirm.")
    InterviewApi.InterviewView approve(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody InterviewApi.ApproveRequest request) {
        return interviews.approve(user.id(), id, request);
    }

    @DeleteMapping("/interviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "discardInterview",
            summary = "Throw an interview away",
            description = "The section keeps the coverage the interview reached.")
    void discard(CurrentUser user, @PathVariable UUID id) {
        interviews.discard(user.id(), id);
    }
}
