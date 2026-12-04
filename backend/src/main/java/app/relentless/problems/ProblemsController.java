package app.relentless.problems;

import app.relentless.common.web.CurrentUser;
import app.relentless.engagement.Client;
import app.relentless.problems.ProblemsApi.ProblemReportRequest;
import app.relentless.problems.ProblemsApi.SomethingOffRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Where the apps report problems and send Something's off notes (SPEC FR-ADM-15, FR-ADM-16). */
@RestController
@Tag(name = "Problems", description = "Errors the apps meet, and Something's off notes (FR-ADM-15, FR-ADM-16)")
class ProblemsController {

    private final ProblemReports reports;

    ProblemsController(ProblemReports reports) {
        this.reports = reports;
    }

    @PostMapping("/api/v1/me/problems")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "reportProblems",
            summary = "Report problems the app met",
            description = "A batch of up to 50 problems: crashes, failed requests, errors shown, logs that failed or"
                    + " went again, and things stuck. No health data: numbers, quoted text, emails and ids are"
                    + " stripped here as well as in the app (FR-ADM-15).")
    void report(
            CurrentUser user,
            @RequestHeader(name = Client.HEADER, required = false) @Nullable String client,
            @Valid @RequestBody ProblemReportRequest request) {
        reports.record(user.id(), Client.of(client).id(), request.build(), request.problems());
    }

    @PostMapping("/api/v1/me/something-off")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "sendSomethingOff",
            summary = "Tell the owner something's off",
            description = "What happened in your words (optional), with the screen and build. The words are sealed"
                    + " with the server's key and only the admin console opens them (FR-ADM-16).")
    void somethingOff(
            CurrentUser user,
            @RequestHeader(name = Client.HEADER, required = false) @Nullable String client,
            @Valid @RequestBody SomethingOffRequest request) {
        reports.note(user.id(), Client.of(client).id(), request.build(), request.screen(), request.words());
    }
}
