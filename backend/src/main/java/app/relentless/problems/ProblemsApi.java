package app.relentless.problems;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the apps send about problems and Something's off notes (SPEC FR-ADM-15, FR-ADM-16). */
public final class ProblemsApi {

    private ProblemsApi() {}

    /** The problem kinds an app can report; the server adds {@code server} itself. */
    /** The longest a note's words may be. */
    static final int WORDS_MAX = 2000;

    static final String KINDS = "crash|request|shown|log_failed|log_retry|stuck";

    /**
     * A batch of problems from one app.
     *
     * @param build the app's build, such as {@code 0.1.0+29411234 a1b2c3d}
     */
    public record ProblemReportRequest(
            @Schema(nullable = true) @Nullable @Size(max = 200)
            String build,

            @NotNull @Size(max = 50) List<@Valid @NotNull ProblemReportItem> problems) {}

    /**
     * One problem, already stripped of numbers, quoted text and ids by the app; the server strips
     * them again (FR-ADM-15).
     *
     * @param kind crash, request, shown, log_failed, log_retry or stuck
     * @param screen the route of the screen it happened on, ids taken out
     * @param method a failed request's HTTP method
     * @param route a failed request's path, ids taken out
     * @param status a failed request's HTTP status, if it got an answer
     * @param message the error's type and message
     * @param stack code locations
     * @param count how many times it happened since the last batch
     */
    public record ProblemReportItem(
            @NotNull
            @Pattern(regexp = KINDS)
            @Schema(allowableValues = {"crash", "request", "shown", "log_failed", "log_retry", "stuck"})
            String kind,

            @Schema(nullable = true) @Nullable @Size(max = 500)
            String screen,

            @Schema(nullable = true) @Nullable @Size(max = 10)
            String method,

            @Schema(nullable = true) @Nullable @Size(max = 500)
            String route,

            @Schema(nullable = true) @Nullable @Min(100) @Max(599)
            Integer status,

            @Schema(nullable = true) @Nullable @Size(max = 2000)
            String message,

            @Schema(nullable = true) @Nullable @Size(max = 8000)
            String stack,

            @Schema(nullable = true) @Nullable @Min(1) @Max(1000)
            Integer count) {}

    /**
     * A Something's off note (FR-ADM-16).
     *
     * @param words what happened, in the person's words; may be empty
     * @param screen the route of the screen they were on, ids taken out
     */
    public record SomethingOffRequest(
            @Schema(nullable = true) @Nullable @Size(max = 200)
            String build,

            @Schema(nullable = true) @Nullable @Size(max = 500)
            String screen,

            @Schema(nullable = true) @Nullable @Size(max = 2000)
            String words) {}
}
