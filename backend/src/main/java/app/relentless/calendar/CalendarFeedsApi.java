package app.relentless.calendar;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Calendar feeds and Coming up (SPEC FR-SRC-08). Simple class names are unique across the API. */
public final class CalendarFeedsApi {

    private CalendarFeedsApi() {}

    @Schema(description = "A calendar you subscribe to. Its link is never returned.")
    public record CalendarFeedView(
            UUID id,
            @Schema(description = "The name you gave it") String name,

            @Schema(description = "The site the link is on, shown in place of the link")
            String host,

            @Schema(nullable = true, description = "The session category it relates to") @Nullable
            UUID categoryId,

            @Schema(description = "Whether items that repeat, such as a timetable's classes, are left out")
            boolean leaveOutRepeats,

            @Schema(description = "Only items whose title has one of these words; empty for all")
            List<String> onlyWords,

            @Schema(description = "Items whose title has one of these words are left out")
            List<String> leaveOutWords,

            @Schema(allowableValues = {"OK", "FAILING"}) String status,
            @Schema(nullable = true) @Nullable Instant lastReadAt,

            @Schema(
                    nullable = true,
                    description = "Why the last read failed: BAD_LINK, PRIVATE_ADDRESS, UNREACHABLE, TIMEOUT,"
                            + " NOT_FOUND, REFUSED, TOO_BIG or NOT_A_CALENDAR")
            @Nullable
            String lastError,

            @Schema(description = "How many of its items are coming up")
            int itemCount) {}

    public record CalendarFeedsResponse(List<CalendarFeedView> feeds, int maxFeeds) {}

    @Schema(description = "A calendar to subscribe to. It's read straight away, and saved only once it reads.")
    public record AddCalendarFeedRequest(
            @NotBlank @Size(max = 60) String name,

            @Schema(description = "The calendar's iCal link, https:// or webcal://") @NotBlank @Size(max = 2000)
            String link,

            @Schema(nullable = true) @Nullable UUID categoryId,

            @Schema(nullable = true, description = "Defaults to true") @Nullable
            Boolean leaveOutRepeats,

            @Schema(nullable = true) @Nullable @Size(max = 20)
            List<@Size(max = 40) String> onlyWords,

            @Schema(nullable = true) @Nullable @Size(max = 20)
            List<@Size(max = 40) String> leaveOutWords) {}

    @Schema(description = "Changes a calendar's name and choices. It's read again with them.")
    public record UpdateCalendarFeedRequest(
            @NotBlank @Size(max = 60) String name,
            @Schema(nullable = true) @Nullable UUID categoryId,
            boolean leaveOutRepeats,
            @NotNull @Size(max = 20) List<@Size(max = 40) String> onlyWords,
            @NotNull @Size(max = 20) List<@Size(max = 40) String> leaveOutWords) {}

    @Schema(description = "A date a calendar brought in. Never a session.")
    public record ComingUpItemView(
            UUID id,
            UUID feedId,
            String feedName,
            @Schema(nullable = true) @Nullable UUID categoryId,
            String title,
            LocalDate day,

            @Schema(nullable = true, description = "When it starts; null when it lasts all day") @Nullable
            Instant at,

            boolean hidden) {}

    public record ComingUpResponse(
            @Schema(description = "Today's and the coming days' items, soonest first")
            List<ComingUpItemView> items,

            @Schema(description = "Whether you have any calendar feeds")
            boolean hasFeeds,

            @Schema(description = "How many of your feeds failed at their last read")
            int failingFeeds) {}

    public record HideComingUpRequest(boolean hidden) {}
}
