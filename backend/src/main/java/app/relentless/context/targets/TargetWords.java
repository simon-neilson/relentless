package app.relentless.context.targets;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A target in words, such as "Daily protein: at least 180 g a day". The same wording goes to the app and to prompts. */
final class TargetWords {

    private TargetWords() {}

    static String summary(
            String name,
            TargetComparator comparator,
            BigDecimal value,
            BigDecimal valueHigh,
            String unit,
            TargetCadence cadence,
            LocalDate validTo) {
        StringBuilder words = new StringBuilder(name).append(": ");
        String suffix = unit == null || unit.isBlank() ? "" : " " + unit.strip();
        switch (comparator) {
            case AT_LEAST -> words.append("at least ").append(plain(value)).append(suffix);
            case AT_MOST -> words.append("at most ").append(plain(value)).append(suffix);
            case EQUAL -> words.append(plain(value)).append(suffix);
            case BETWEEN ->
                words.append(plain(value))
                        .append(" to ")
                        .append(plain(valueHigh == null ? value : valueHigh))
                        .append(suffix);
        }
        switch (cadence) {
            case DAILY -> words.append(" a day");
            case WEEKLY -> words.append(" a week");
            case MONTHLY -> words.append(" a month");
            case BY_DATE -> {
                if (validTo != null) {
                    words.append(" by ").append(validTo);
                }
            }
            case ONGOING -> {}
        }
        return words.toString();
    }

    /** 180, not 180.0000 or 1.8E+2. */
    static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 0 ? stripped.setScale(0) : stripped).toPlainString();
    }
}
