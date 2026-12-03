package app.relentless.logging;

import java.math.BigDecimal;

/**
 * The checks the database made on an entry's values before they were encrypted (FR-KEY-01). A
 * value that fails one is a bug in the caller, as the API validates what people send.
 */
final class Checks {

    private Checks() {}

    static <T> T required(String name, T value) {
        if (value == null) {
            throw new IllegalArgumentException("An entry needs its " + name);
        }
        return value;
    }

    static void text(String name, String value, int min, int max) {
        if (value != null && (value.length() < min || value.length() > max)) {
            throw new IllegalArgumentException("An entry's " + name + " must be " + min + " to " + max + " characters");
        }
        if (value == null && min > 0) {
            throw new IllegalArgumentException("An entry needs its " + name);
        }
    }

    static void atLeast(String name, BigDecimal value, int min) {
        if (value != null && value.compareTo(BigDecimal.valueOf(min)) < 0) {
            throw new IllegalArgumentException("An entry's " + name + " can't be below " + min);
        }
    }

    static void above(String name, BigDecimal value, int min) {
        if (value != null && value.compareTo(BigDecimal.valueOf(min)) <= 0) {
            throw new IllegalArgumentException("An entry's " + name + " must be above " + min);
        }
    }

    static void between(String name, BigDecimal value, int min, int max) {
        atLeast(name, value, min);
        if (value != null && value.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new IllegalArgumentException("An entry's " + name + " can't be above " + max);
        }
    }
}
