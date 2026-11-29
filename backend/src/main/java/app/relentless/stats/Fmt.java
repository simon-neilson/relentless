package app.relentless.stats;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Numbers and dates as Show the working writes them, in Australian English. */
final class Fmt {

    private static final Locale AU = Locale.forLanguageTag("en-AU");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", AU);

    private Fmt() {}

    static String kcal(Double value) {
        return value == null ? "none" : number(value, 0);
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
        // A true minus sign, as the design uses.
        return format.format(value).replace('-', '−');
    }

    static String percent(double share) {
        return Math.round(share * 100) + "%";
    }

    static String date(LocalDate date) {
        return date.format(DAY);
    }

    /** A value in brackets when negative, so a filled-in formula stays readable: 2,300 − (−440). */
    static String signed(Double value, int places) {
        String text = number(value, places);
        return value != null && value < 0 ? "(" + text + ")" : text;
    }
}
