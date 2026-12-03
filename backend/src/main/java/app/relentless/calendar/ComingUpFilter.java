package app.relentless.calendar;

import app.relentless.calendar.ICalendar.Event;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Which of a calendar's events become Coming up (FR-SRC-08): those in the window, not cancelled,
 * with a title, and passing the person's choices. A timetable's classes repeat, so by default an event
 * that repeats, or whose title comes up {@value #ROUTINE} or more times in the window, is left out.
 */
final class ComingUpFilter {

    static final int ROUTINE = 3;

    private ComingUpFilter() {}

    record Choices(boolean leaveOutRepeats, List<String> onlyWords, List<String> leaveOutWords) {}

    static List<Event> keep(List<Event> events, LocalDate from, LocalDate to, Choices choices) {
        List<Event> inWindow = events.stream()
                .filter(e -> !e.cancelled() && !e.title().isBlank())
                .filter(e -> !e.day().isBefore(from) && !e.day().isAfter(to))
                .toList();
        Map<String, Long> titles =
                inWindow.stream().collect(Collectors.groupingBy(e -> normal(e.title()), Collectors.counting()));
        List<String> only = words(choices.onlyWords());
        List<String> leaveOut = words(choices.leaveOutWords());
        return inWindow.stream()
                .filter(e -> !choices.leaveOutRepeats() || (!e.repeats() && titles.get(normal(e.title())) < ROUTINE))
                .filter(e -> only.isEmpty() || only.stream().anyMatch(normal(e.title())::contains))
                .filter(e -> leaveOut.stream().noneMatch(normal(e.title())::contains))
                .collect(Collectors.toMap(Event::uid, Function.identity(), (a, b) -> a))
                .values()
                .stream()
                .toList();
    }

    private static List<String> words(List<String> words) {
        return words.stream()
                .map(ComingUpFilter::normal)
                .filter(w -> !w.isEmpty())
                .toList();
    }

    private static String normal(String text) {
        return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
