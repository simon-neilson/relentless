package app.relentless.calendar;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Calendar feeds ({@code relentless.calendar-feeds}, SPEC FR-SRC-08).
 *
 * @param daysAhead how far ahead a feed's items are brought in
 * @param readAfter how old a feed's last read may be before opening the app reads it again
 * @param coachDays how many days ahead the coach sees
 * @param maxFeeds the most feeds one person can add
 * @param maxBytes the largest calendar read
 * @param timeout how long reading a calendar may take
 * @param allowLocalAddresses tests only: lets a calendar be served over plain http on this machine.
 *     Prod refuses to start with it.
 */
@Validated
@ConfigurationProperties("relentless.calendar-feeds")
public record CalendarFeedProperties(
        @DefaultValue("60") @Min(1) @Max(366) int daysAhead,
        @DefaultValue("6h") @NotNull Duration readAfter,
        @DefaultValue("14") @Min(1) @Max(60) int coachDays,
        @DefaultValue("10") @Min(1) @Max(50) int maxFeeds,
        @DefaultValue("2MB") @NotNull DataSize maxBytes,
        @DefaultValue("15s") @NotNull Duration timeout,
        @DefaultValue("false") boolean allowLocalAddresses) {}
