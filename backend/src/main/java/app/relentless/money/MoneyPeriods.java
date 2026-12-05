package app.relentless.money;

import java.time.LocalDate;

/** The money month (FR-MON-10): from the day the person chooses, such as payday, to the day before it. */
final class MoneyPeriods {

    private MoneyPeriods() {}

    record Period(LocalDate from, LocalDate to) {

        boolean contains(LocalDate day) {
            return !day.isBefore(from) && !day.isAfter(to);
        }

        /** Days in the period, both ends counted. */
        long days() {
            return to.toEpochDay() - from.toEpochDay() + 1;
        }
    }

    /** The money month holding {@code day}, for a month that starts on {@code startDay} (1 to 28). */
    static Period monthOf(LocalDate day, int startDay) {
        if (startDay < 1 || startDay > 28) {
            throw new IllegalArgumentException("A money month starts on a day from 1 to 28.");
        }
        LocalDate start = day.getDayOfMonth() >= startDay
                ? day.withDayOfMonth(startDay)
                : day.minusMonths(1).withDayOfMonth(startDay);
        return new Period(start, start.plusMonths(1).minusDays(1));
    }
}
