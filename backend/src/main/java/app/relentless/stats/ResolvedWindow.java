package app.relentless.stats;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** The dates a window covers, both ends included. */
public record ResolvedWindow(String spec, LocalDate from, LocalDate to) {

    public int days() {
        return (int) ChronoUnit.DAYS.between(from, to) + 1;
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(from) && !date.isAfter(to);
    }
}
