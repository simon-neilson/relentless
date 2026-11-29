package app.relentless.stats;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;

/**
 * A period to compute over (SPEC §5.5), written as a short string so screens and Claude's tools pass
 * the same thing:
 *
 * <ul>
 *   <li>{@code last:30}, or {@code last:30@2026-08-08}: the last N days, ending today or on a date
 *   <li>{@code range:2026-01-01..2026-02-14}: an explicit range, both ends included
 *   <li>{@code week} or {@code week:2026-08-05}: the calendar week holding today or a date
 *   <li>{@code month} or {@code month:2026-08}: a calendar month
 *   <li>{@code since:2026-01-01}: from a date to today
 *   <li>{@code all}: from the first entry to today
 * </ul>
 */
public sealed interface Window {

    String spec();

    /** The dates this window covers. */
    ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest);

    static Window parse(String spec) {
        if (spec == null || spec.isBlank()) {
            throw new InvalidWindowException("A window is required, such as last:30");
        }
        String text = spec.strip();
        try {
            if (text.equals("all")) {
                return new AllTime();
            }
            if (text.equals("week")) {
                return new Week(null);
            }
            if (text.equals("month")) {
                return new Month(null);
            }
            int colon = text.indexOf(':');
            if (colon < 0) {
                throw new InvalidWindowException("Unknown window " + text);
            }
            String kind = text.substring(0, colon);
            String rest = text.substring(colon + 1);
            return switch (kind) {
                case "last" -> {
                    int at = rest.indexOf('@');
                    int days = Integer.parseInt(at < 0 ? rest : rest.substring(0, at));
                    if (days < 1 || days > 3660) {
                        throw new InvalidWindowException("last:N needs N between 1 and 3660");
                    }
                    yield new LastDays(days, at < 0 ? null : LocalDate.parse(rest.substring(at + 1)));
                }
                case "range" -> {
                    String[] ends = rest.split("\\.\\.", 2);
                    if (ends.length != 2) {
                        throw new InvalidWindowException("range needs two dates: range:FROM..TO");
                    }
                    LocalDate from = LocalDate.parse(ends[0]);
                    LocalDate to = LocalDate.parse(ends[1]);
                    if (to.isBefore(from) || from.plusDays(3660).isBefore(to)) {
                        throw new InvalidWindowException("range must run forwards, and for at most 10 years");
                    }
                    yield new Range(from, to);
                }
                case "week" -> new Week(LocalDate.parse(rest));
                case "month" -> new Month(YearMonth.parse(rest));
                case "since" -> new Since(LocalDate.parse(rest));
                default -> throw new InvalidWindowException("Unknown window " + kind);
            };
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new InvalidWindowException("Can't read the window " + text);
        }
    }

    record LastDays(int days, LocalDate endingOn) implements Window {
        @Override
        public String spec() {
            return "last:" + days + (endingOn == null ? "" : "@" + endingOn);
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            LocalDate to = endingOn == null ? today : endingOn;
            return new ResolvedWindow(spec(), to.minusDays(days - 1L), to);
        }
    }

    record Range(LocalDate from, LocalDate to) implements Window {
        @Override
        public String spec() {
            return "range:" + from + ".." + to;
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            return new ResolvedWindow(spec(), from, to);
        }
    }

    record Week(LocalDate containing) implements Window {
        @Override
        public String spec() {
            return containing == null ? "week" : "week:" + containing;
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            LocalDate day = containing == null ? today : containing;
            LocalDate from = day.with(TemporalAdjusters.previousOrSame(weekStart));
            return new ResolvedWindow(spec(), from, from.plusDays(6));
        }
    }

    record Month(YearMonth month) implements Window {
        @Override
        public String spec() {
            return month == null ? "month" : "month:" + month;
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            YearMonth m = month == null ? YearMonth.from(today) : month;
            return new ResolvedWindow(spec(), m.atDay(1), m.atEndOfMonth());
        }
    }

    record Since(LocalDate from) implements Window {
        @Override
        public String spec() {
            return "since:" + from;
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            return new ResolvedWindow(spec(), from, today.isBefore(from) ? from : today);
        }
    }

    record AllTime() implements Window {
        @Override
        public String spec() {
            return "all";
        }

        @Override
        public ResolvedWindow resolve(LocalDate today, DayOfWeek weekStart, Optional<LocalDate> earliest) {
            LocalDate from = earliest.filter(d -> !d.isAfter(today)).orElse(today);
            return new ResolvedWindow(spec(), from, today);
        }
    }
}
