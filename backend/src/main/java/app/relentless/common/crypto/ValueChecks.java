package app.relentless.common.crypto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The checks the database made on values before they were encrypted (FR-KEY-01), which it can no
 * longer make. A value that fails one is a bug in the caller, as the API validates what people
 * send.
 */
public final class ValueChecks {

    private ValueChecks() {}

    public static <T> T required(String name, T value) {
        if (value == null) {
            throw new IllegalArgumentException("A record needs its " + name);
        }
        return value;
    }

    public static void text(String name, String value, int min, int max) {
        if (value != null && (value.length() < min || value.length() > max)) {
            throw new IllegalArgumentException("A record's " + name + " must be " + min + " to " + max + " characters");
        }
        if (value == null && min > 0) {
            throw new IllegalArgumentException("A record needs its " + name);
        }
    }

    public static void atLeast(String name, BigDecimal value, int min) {
        if (value != null && value.compareTo(BigDecimal.valueOf(min)) < 0) {
            throw new IllegalArgumentException("A record's " + name + " can't be below " + min);
        }
    }

    public static void above(String name, BigDecimal value, int min) {
        if (value != null && value.compareTo(BigDecimal.valueOf(min)) <= 0) {
            throw new IllegalArgumentException("A record's " + name + " must be above " + min);
        }
    }

    public static void between(String name, BigDecimal value, int min, int max) {
        atLeast(name, value, min);
        if (value != null && value.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new IllegalArgumentException("A record's " + name + " can't be above " + max);
        }
    }

    public static void atLeast(String name, Integer value, int min) {
        atLeast(name, value == null ? null : BigDecimal.valueOf(value), min);
    }

    public static void between(String name, Integer value, int min, int max) {
        between(name, value == null ? null : BigDecimal.valueOf(value), min, max);
    }

    /** Rounded to the scale its numeric column had, as the database rounded it. */
    public static BigDecimal scaled(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }
}
