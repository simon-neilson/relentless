package app.relentless.sharing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A manager's People (SPEC FR-SHR-06): the people sharing with them, and their code. */
public final class PeopleApi {

    private PeopleApi() {}

    /**
     * A manager's code and what it asks for (FR-SHR-02).
     *
     * @param code the code to give people, in groups such as {@code 7KQ2-M9XD-4TPA}
     * @param categories the session categories it asks for, by starter key, with their names
     * @param joined how many people have joined with any of the manager's codes (FR-SHR-10)
     */
    public record PeopleCode(String code, List<PeopleAsk> categories, boolean body, long joined) {}

    /** A category a code asks for, by its starter key. */
    public record PeopleAsk(String key, String name) {}

    /** The categories a code can ask for: the starter catalogue's (FR-SHR-02). */
    public record PeopleAskOptions(List<PeopleAsk> categories) {}

    /** Make a new code with this ask, voiding the old one for anyone who hasn't used it (FR-SHR-02). */
    public record PeopleCodeRequest(
            @NotNull @Size(min = 1, max = 20) List<String> categoryKeys, boolean body) {}

    /**
     * Someone sharing with the manager, as the list shows them (FR-SHR-06).
     *
     * @param name the person's preferred name
     * @param label the manager's own label for them, which only the manager sees; null without one
     * @param shares what they share: their own category names, and "Body measurements" when shared
     * @param privateAccount the person is in Private custody: figures are as of their last use (FR-SHR-08)
     * @param endedAt set for a week after sharing ends, then the row goes (FR-SHR-09)
     * @param lastSession their latest session in a shared category; null if none yet
     * @param sessionsThisWeek sessions this week (the person's week) in shared categories
     * @param weeklyTarget the target of a shared goal counting sessions each week, if they have one
     * @param recordsThisWeek personal records set this week
     * @param newSinceLook something happened since the manager last looked
     */
    public record PersonSummary(
            UUID shareId,
            String name,
            @Schema(nullable = true) String label,
            Instant since,
            List<String> shares,
            boolean privateAccount,
            @Schema(nullable = true) Instant endedAt,
            @Schema(nullable = true) Instant lastViewedAt,
            @Schema(nullable = true) PersonLastSession lastSession,
            int sessionsThisWeek,
            @Schema(nullable = true) Integer weeklyTarget,
            int recordsThisWeek,
            boolean newSinceLook) {}

    /** The manager's own label for a person (FR-SHR-06); blank clears it. Only the manager sees it. */
    public record PersonLabelRequest(@Size(max = 60) String label) {}

    /** A person's latest session (FR-SHR-06). */
    public record PersonLastSession(
            LocalDate day,
            String name,
            @Schema(nullable = true) Instant startedAt) {}

    /**
     * The manager's People.
     *
     * @param code null until the manager makes one
     */
    public record PeopleResponse(
            List<PersonSummary> people,
            @Schema(nullable = true) PeopleCode code,
            long joined) {}
}
