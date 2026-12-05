package app.relentless.calendar;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Reads the events in an iCalendar file (RFC 5545), as much as Coming up needs: each event's id, title,
 * start, and whether it repeats or was cancelled (FR-SRC-08). Repeats aren't expanded: an event that
 * repeats is one a person leaves out by default. Everything else in the file is skipped.
 */
final class ICalendar {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    private ICalendar() {}

    /**
     * One event.
     *
     * @param uid its id in the calendar, with the occurrence it changes when it changes one
     * @param day its day, in the person's time zone when it has a time
     * @param at when it starts; null when it lasts all day
     * @param repeats whether it repeats, or is one occurrence of something that does
     */
    record Event(
            String uid,
            String title,
            LocalDate day,
            @Nullable Instant at,
            boolean repeats,
            boolean cancelled) {}

    /** Thrown for text that isn't a calendar. */
    static final class NotACalendarException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotACalendarException() {
            super("not a calendar");
        }
    }

    /**
     * @param zone the person's time zone, for times written without one and zones Java doesn't know
     */
    static List<Event> events(String text, ZoneId zone) {
        List<String> lines = unfold(text);
        if (lines.stream().noneMatch(l -> l.equalsIgnoreCase("BEGIN:VCALENDAR"))) {
            throw new NotACalendarException();
        }
        List<Event> events = new ArrayList<>();
        Map<String, Property> event = null;
        int depth = 0;
        for (String line : lines) {
            if (line.equalsIgnoreCase("BEGIN:VEVENT")) {
                event = new HashMap<>();
                depth = 0;
                continue;
            }
            if (event == null) {
                continue;
            }
            if (line.regionMatches(true, 0, "BEGIN:", 0, 6)) {
                depth++; // an alarm inside the event: its properties aren't the event's
                continue;
            }
            if (line.regionMatches(true, 0, "END:", 0, 4)) {
                if (depth > 0) {
                    depth--;
                    continue;
                }
                if (line.equalsIgnoreCase("END:VEVENT")) {
                    Event read = event(event, zone);
                    if (read != null) {
                        events.add(read);
                    }
                    event = null;
                }
                continue;
            }
            if (depth == 0) {
                Property property = Property.parse(line);
                if (property != null) {
                    event.putIfAbsent(property.name(), property);
                }
            }
        }
        return events;
    }

    private static @Nullable Event event(Map<String, Property> p, ZoneId zone) {
        Property start = p.get("DTSTART");
        if (start == null) {
            return null;
        }
        Start when = start(start, zone);
        if (when == null) {
            return null;
        }
        Property summary = p.get("SUMMARY");
        String title = summary == null ? "" : unescape(summary.value()).strip();
        Property uid = p.get("UID");
        Property recurrenceId = p.get("RECURRENCE-ID");
        String id = (uid == null ? "" : uid.value().strip())
                + (recurrenceId == null ? "" : "|" + recurrenceId.value().strip());
        if (uid == null) {
            id = "no-uid|" + title + "|" + start.value();
        }
        boolean repeats = p.containsKey("RRULE") || p.containsKey("RDATE") || recurrenceId != null;
        Property status = p.get("STATUS");
        boolean cancelled = status != null && status.value().strip().equalsIgnoreCase("CANCELLED");
        return new Event(id, title, when.day(), when.at(), repeats, cancelled);
    }

    private record Start(LocalDate day, @Nullable Instant at) {}

    private static @Nullable Start start(Property start, ZoneId zone) {
        String value = start.value().strip();
        try {
            if ("DATE".equalsIgnoreCase(start.params().get("VALUE")) || value.length() == 8) {
                return new Start(LocalDate.parse(value.substring(0, 8), DATE), null);
            }
            boolean utc = value.endsWith("Z") || value.endsWith("z");
            LocalDateTime local = LocalDateTime.parse(utc ? value.substring(0, value.length() - 1) : value, DATE_TIME);
            ZoneId written = utc ? ZoneOffset.UTC : zone(start.params().get("TZID"), zone);
            Instant at = local.atZone(written).toInstant();
            return new Start(LocalDate.ofInstant(at, zone), at);
        } catch (DateTimeException | StringIndexOutOfBoundsException e) {
            return null;
        }
    }

    /** The zone a time names, or the person's own when it names none Java knows (some name zones their own way). */
    private static ZoneId zone(@Nullable String tzid, ZoneId fallback) {
        if (tzid == null || tzid.isBlank()) {
            return fallback;
        }
        String name = tzid.strip();
        if (name.startsWith("/")) {
            name = name.substring(1);
        }
        try {
            return ZoneId.of(name);
        } catch (DateTimeException e) {
            return fallback;
        }
    }

    /** Joins folded lines: a line that starts with a space or a tab continues the one before. */
    static List<String> unfold(String text) {
        String body = text.startsWith("﻿") ? text.substring(1) : text;
        List<String> lines = new ArrayList<>();
        StringBuilder current = null;
        for (String raw : body.split("\r\n|\n|\r", -1)) {
            if (!raw.isEmpty() && (raw.charAt(0) == ' ' || raw.charAt(0) == '\t') && current != null) {
                current.append(raw, 1, raw.length());
                continue;
            }
            if (current != null) {
                lines.add(current.toString());
            }
            current = new StringBuilder(raw);
        }
        if (current != null && !current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    static String unescape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                out.append(
                        switch (next) {
                            case 'n', 'N' -> ' ';
                            default -> next;
                        });
            } else {
                out.append(c);
            }
        }
        return out.toString().replaceAll("\\s+", " ");
    }

    /** A content line: its name, its parameters and its value. */
    private record Property(String name, Map<String, String> params, String value) {

        static @Nullable Property parse(String line) {
            int colon = valueStart(line);
            if (colon < 0) {
                return null;
            }
            String head = line.substring(0, colon);
            String value = line.substring(colon + 1);
            String[] parts = head.split(";");
            Map<String, String> params = new HashMap<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq > 0) {
                    String v = parts[i].substring(eq + 1);
                    if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
                        v = v.substring(1, v.length() - 1);
                    }
                    params.put(parts[i].substring(0, eq).toUpperCase(Locale.ROOT), v);
                }
            }
            return new Property(parts[0].toUpperCase(Locale.ROOT), params, value);
        }

        /** The first colon outside a quoted parameter value. */
        private static int valueStart(String line) {
            boolean quoted = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') {
                    quoted = !quoted;
                } else if (c == ':' && !quoted) {
                    return i;
                }
            }
            return -1;
        }
    }
}
