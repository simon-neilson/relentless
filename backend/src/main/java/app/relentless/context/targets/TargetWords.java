package app.relentless.context.targets;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A target in words, such as "Daily protein: at least 180 g a day". The same wording goes to the app and to prompts. */
final class TargetWords {

    private static final Pattern NUMBER = Pattern.compile("(?<![\\d.])\\d+(?:\\.\\d+)?(?![\\d.])");

    private TargetWords() {}

    /**
     * A goal's name that agrees with its target (FR-GOAL-04, D75). A name stating one number inside
     * a range target, such as "Train 5 days a week" on a target of 4 to 6, says the range instead:
     * "Train 4 to 6 days a week". Any other name is left as it is, since a number in it may be in
     * another unit or a date.
     */
    static String agreeing(String name, TargetComparator comparator, BigDecimal value, BigDecimal valueHigh) {
        if (name == null || comparator != TargetComparator.BETWEEN || value == null || valueHigh == null) {
            return name;
        }
        Matcher m = NUMBER.matcher(name);
        if (!m.find()) {
            return name;
        }
        int start = m.start();
        int end = m.end();
        BigDecimal stated = new BigDecimal(m.group());
        if (m.find()) {
            return name;
        }
        BigDecimal low = value.min(valueHigh);
        BigDecimal high = value.max(valueHigh);
        if (stated.compareTo(low) <= 0 || stated.compareTo(high) >= 0) {
            return name;
        }
        return name.substring(0, start) + plain(low) + " to " + plain(high) + name.substring(end);
    }

    /**
     * A goal's name after its figure was edited: a name that states the old figure once, such as
     * "Target weight 95kg", states the new one ("Target weight 96kg"), so the name doesn't keep
     * saying the old target. Any other name is left as it is.
     */
    static String following(String name, BigDecimal before, BigDecimal after) {
        if (name == null || before == null || after == null || before.compareTo(after) == 0) {
            return name;
        }
        Matcher m = NUMBER.matcher(name);
        int start = -1;
        int end = -1;
        int count = 0;
        while (m.find()) {
            if (new BigDecimal(m.group()).compareTo(before) == 0) {
                start = m.start();
                end = m.end();
                count++;
            }
        }
        if (count != 1) {
            return name;
        }
        return name.substring(0, start) + plain(after) + name.substring(end);
    }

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
