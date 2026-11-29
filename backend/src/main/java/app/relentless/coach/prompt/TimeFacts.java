package app.relentless.coach.prompt;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The moment a run happens and the period it covers (FR-COACH-07). They change with every request,
 * so they go in a system message after the cached prompt (SPEC §6.3), not in the prompt itself.
 *
 * @param notes further lines, such as warning signs found in what the user wrote
 */
public record TimeFacts(
        ZonedDateTime now, LocalDate periodStart, LocalDate periodEnd, DayOfWeek weekStart, List<String> notes) {

    private static final Locale AU = Locale.forLanguageTag("en-AU");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", AU);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", AU);

    public TimeFacts withNote(String note) {
        List<String> more = new ArrayList<>(notes);
        more.add(note);
        return new TimeFacts(now, periodStart, periodEnd, weekStart, List.copyOf(more));
    }

    /** The system message's text. */
    public String message() {
        StringBuilder text = new StringBuilder();
        text.append("Now: ")
                .append(DAY.format(now))
                .append(", ")
                .append(TIME.format(now).toLowerCase(AU))
                .append(" (")
                .append(now.getZone().getId())
                .append(", UTC")
                .append(
                        now.getOffset().getId().equals("Z")
                                ? "+00:00"
                                : now.getOffset().getId())
                .append(").\n");
        if (periodStart.equals(periodEnd)) {
            text.append("This covers ").append(DAY.format(periodStart)).append(".\n");
        } else {
            text.append("This covers ")
                    .append(DAY.format(periodStart))
                    .append(" to ")
                    .append(DAY.format(periodEnd))
                    .append(".\n");
        }
        LocalDate thisWeek = now.toLocalDate().with(TemporalAdjusters.previousOrSame(weekStart));
        text.append("The user's week starts on ")
                .append(weekStart.getDisplayName(TextStyle.FULL, AU))
                .append("; this week began ")
                .append(DAY.format(thisWeek))
                .append('.');
        for (String note : notes) {
            text.append('\n').append(note);
        }
        return text.toString();
    }
}
