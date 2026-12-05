package app.relentless.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.calendar.ComingUpFilter.Choices;
import app.relentless.calendar.ICalendar.Event;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reading a calendar's events, and which become Coming up (FR-SRC-08). Made-up calendars. */
class ICalendarTest {

    private static final ZoneId MELBOURNE = ZoneId.of("Australia/Melbourne");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    static final String CALENDAR = String.join(
            "\r\n",
            "BEGIN:VCALENDAR",
            "VERSION:2.0",
            "PRODID:-//Made up//EN",
            "BEGIN:VEVENT",
            "UID:task-1@example.test",
            "DTSTART;VALUE=DATE:20261208",
            "SUMMARY:Maths test\\, chapter 4",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:event-2@example.test",
            "DTSTART;TZID=Australia/Melbourne:20261210T090000",
            "SUMMARY:Science proj",
            " ect due",
            "BEGIN:VALARM",
            "SUMMARY:Not the title",
            "END:VALARM",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:weekly@example.test",
            "DTSTART:20261204T013000Z",
            "RRULE:FREQ=WEEKLY",
            "SUMMARY:Club training",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:class-a",
            "DTSTART;TZID=AUS Eastern Standard Time:20261204T090000",
            "SUMMARY:English",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:class-b",
            "DTSTART;TZID=AUS Eastern Standard Time:20261205T090000",
            "SUMMARY:English",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:class-c",
            "DTSTART;TZID=AUS Eastern Standard Time:20261207T090000",
            "SUMMARY:english",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:cancelled",
            "DTSTART;VALUE=DATE:20261209",
            "SUMMARY:Excursion",
            "STATUS:CANCELLED",
            "END:VEVENT",
            "BEGIN:VEVENT",
            "UID:long-ago",
            "DTSTART;VALUE=DATE:20250101",
            "SUMMARY:Last year",
            "END:VEVENT",
            "END:VCALENDAR",
            "");

    @Test
    void readsEachEventsTitleDayAndTime() {
        List<Event> events = ICalendar.events(CALENDAR, MELBOURNE);
        assertThat(events).hasSize(8);
        Event test = events.get(0);
        assertThat(test.title()).isEqualTo("Maths test, chapter 4");
        assertThat(test.day()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(test.at()).isNull();

        Event project = events.get(1);
        assertThat(project.title()).isEqualTo("Science project due");
        assertThat(project.at()).isEqualTo(Instant.parse("2026-12-09T22:00:00Z"));
        assertThat(project.day()).isEqualTo(LocalDate.of(2026, 12, 10));

        Event weekly = events.get(2);
        assertThat(weekly.repeats()).isTrue();
        assertThat(weekly.day()).isEqualTo(LocalDate.of(2026, 12, 4));

        // A zone Java doesn't know is read in the person's own.
        assertThat(events.get(3).at()).isEqualTo(Instant.parse("2026-12-03T22:00:00Z"));
        assertThat(events.get(6).cancelled()).isTrue();
    }

    @Test
    void textThatIsntACalendarIsRefused() {
        assertThatThrownBy(() -> ICalendar.events("<html>Sign in</html>", MELBOURNE))
                .isInstanceOf(ICalendar.NotACalendarException.class);
    }

    @Test
    void whatRepeatsIsLeftOutByDefault() {
        List<Event> kept = ComingUpFilter.keep(
                ICalendar.events(CALENDAR, MELBOURNE),
                TODAY,
                TODAY.plusDays(60),
                new Choices(true, List.of(), List.of()));
        assertThat(kept)
                .extracting(Event::title)
                .containsExactlyInAnyOrder("Maths test, chapter 4", "Science project due");
    }

    @Test
    void repeatsCanBeKeptAndWordsChooseWhatComesIn() {
        List<Event> events = ICalendar.events(CALENDAR, MELBOURNE);
        assertThat(ComingUpFilter.keep(events, TODAY, TODAY.plusDays(60), new Choices(false, List.of(), List.of())))
                .hasSize(6);
        assertThat(ComingUpFilter.keep(
                        events, TODAY, TODAY.plusDays(60), new Choices(true, List.of("TEST"), List.of())))
                .extracting(Event::title)
                .containsExactly("Maths test, chapter 4");
        assertThat(ComingUpFilter.keep(
                        events, TODAY, TODAY.plusDays(60), new Choices(true, List.of(), List.of("maths"))))
                .extracting(Event::title)
                .containsExactly("Science project due");
    }
}
