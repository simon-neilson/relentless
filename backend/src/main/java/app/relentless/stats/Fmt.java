package app.relentless.stats;

import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Numbers and dates as Show the working writes them, in Australian English. A half rounds away from
 * zero, as the phone and the web round, so a sentence written here and a figure drawn there agree.
 */
final class Fmt {

    private static final Locale AU = Locale.forLanguageTag("en-AU");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", AU);
    private static final DateTimeFormatter DAY_OF_MONTH = DateTimeFormatter.ofPattern("d MMM", AU);
    private static final DateTimeFormatter DAY_LONG = DateTimeFormatter.ofPattern("d MMMM", AU);

    private Fmt() {}

    /**
     * Whole kcal, from the value as the API sends it (to a hundredth), so it reads the same in a
     * sentence as on the screen that rounds what it was sent.
     */
    static String kcal(Double value) {
        return value == null ? "none" : number(StatsApi.round(value, 2), 0);
    }

    static String kg(Double value) {
        return value == null ? "none" : number(value, 2);
    }

    static String number(Double value, int places) {
        if (value == null) {
            return "none";
        }
        NumberFormat format = NumberFormat.getNumberInstance(AU);
        format.setMinimumFractionDigits(places);
        format.setMaximumFractionDigits(places);
        format.setRoundingMode(RoundingMode.HALF_UP);
        // A true minus sign, as the design uses.
        return format.format(value).replace('-', '−');
    }

    /** A weigh-in as it was entered: to a tenth of a kilo, or a hundredth when it has one. */
    static String weighIn(double kg) {
        NumberFormat format = NumberFormat.getNumberInstance(AU);
        format.setMinimumFractionDigits(1);
        format.setMaximumFractionDigits(2);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(kg).replace('-', '−');
    }

    static String percent(double share) {
        return Math.round(share * 100) + "%";
    }

    static String date(LocalDate date) {
        return date.format(DAY);
    }

    /** A date with no year, such as 3 Dec, for a day close to the one being explained. */
    static String dayOfMonth(LocalDate date) {
        return date.format(DAY_OF_MONTH);
    }

    /** A date with no year and the month in full, as a sentence gives it: 3 June. */
    static String dayLong(LocalDate date) {
        return date.format(DAY_LONG);
    }

    /**
     * Two dates as a sentence gives a stretch of days after "from": 3 to 30 June, or 21 April to 30
     * June. A stretch of one day is that day.
     */
    static String range(LocalDate from, LocalDate to) {
        return from.equals(to) ? dayLong(from) : joined(from, to, " to ");
    }

    /** The same after "between": 3 and 30 June. */
    static String between(LocalDate from, LocalDate to) {
        return joined(from, to, " and ");
    }

    private static String joined(LocalDate from, LocalDate to, String with) {
        boolean sameMonth = from.getYear() == to.getYear() && from.getMonth() == to.getMonth();
        return (sameMonth ? String.valueOf(from.getDayOfMonth()) : dayLong(from)) + with + dayLong(to);
    }

    /** A count with its noun: 1 day, 3 days. */
    static String count(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    /** A value in brackets when negative, so a filled-in formula stays readable: 2,300 − (−440). */
    static String signed(Double value, int places) {
        String text = number(value, places);
        return value != null && value < 0 ? "(" + text + ")" : text;
    }
}
