package app.relentless.context.refresh;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response shapes for {@code /api/v1/context/refresh}. */
public final class RefreshApi {

    private RefreshApi() {}

    /** Why a section is worth refreshing (FR-CTX-07). */
    public enum Reason {
        /** Active and unchanged for longer than its review interval. */
        REVIEW_DUE,
        /** A Goals & phases section whose last day has passed. */
        GOAL_DATE_PASSED,
        /** An Events section whose last day has passed. */
        EVENT_ENDED,
        /** Another active section whose last day has passed. */
        SECTION_ENDED,
        /** A confirmed target to reach by a date that has passed. */
        TARGET_DATE_PASSED
    }

    /**
     * One suggestion to bring part of your context up to date.
     *
     * @param targetId the target concerned, for {@code TARGET_DATE_PASSED}; null otherwise
     * @param date the day that passed; null for {@code REVIEW_DUE}
     * @param message the suggestion in words, ready to show
     */
    public record Suggestion(
            Reason reason,
            UUID sectionId,
            String sectionTitle,
            @Schema(nullable = true) UUID targetId,
            @Schema(nullable = true) LocalDate date,
            String message) {}

    /** @param suggestions in section order */
    public record RefreshResponse(List<Suggestion> suggestions) {}
}
