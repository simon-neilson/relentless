package app.relentless.problems;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.engagement.Client;
import app.relentless.problems.ProblemsApi.ProblemReportRequest;
import app.relentless.problems.ProblemsApi.SomethingOffRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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
        reports.note(user.id(), Client.of(client).id(), request.build(), request.screen(), request.words(), null);
    }

    @PostMapping(value = "/api/v1/me/something-off/with-screenshot", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "sendSomethingOffWithScreenshot",
            summary = "Tell the owner something's off, with a screenshot",
            description = "As sendSomethingOff, with a picture of the screen the person was on, which they saw and"
                    + " chose to send: a PNG or JPEG under 8 MB. It may show health data, so it's cleaned, sealed"
                    + " with the server's key, shown only in the admin console's Problems page, and erased after"
                    + " 30 days (FR-ADM-16).")
    void somethingOffWithScreenshot(
            CurrentUser user,
            @RequestHeader(name = Client.HEADER, required = false) @Nullable String client,
            @RequestPart("screenshot") MultipartFile screenshot,
            @RequestPart(value = "build", required = false) @Nullable String build,
            @RequestPart(value = "screen", required = false) @Nullable String screen,
            @RequestPart(value = "words", required = false) @Nullable String words)
            throws IOException {
        if (words != null && words.length() > ProblemsApi.WORDS_MAX) {
            throw Problems.badRequest("Say it in at most " + ProblemsApi.WORDS_MAX + " characters.");
        }
        // As the JSON request's limits (SomethingOffRequest).
        if ((build != null && build.length() > 200) || (screen != null && screen.length() > 500)) {
            throw Problems.badRequest("The build or screen is too long.");
        }
        reports.note(user.id(), Client.of(client).id(), build, screen, words, screenshot.getBytes());
    }
}
