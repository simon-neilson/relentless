package app.relentless.logging;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.Map;

/**
 * Converts values entered in another unit into a type's stored unit (FR-NLI-05: kg and lb, km and
 * miles). Code converts, never Claude (P2).
 */
final class UnitConversion {

    /** Each unit's size in its family's base unit (kg, cm, km). */
    private static final Map<String, Factor> FACTORS = Map.ofEntries(
            Map.entry("kg", new Factor("mass", new BigDecimal("1"))),
            Map.entry("g", new Factor("mass", new BigDecimal("0.001"))),
            Map.entry("lb", new Factor("mass", new BigDecimal("0.45359237"))),
            Map.entry("st", new Factor("mass", new BigDecimal("6.35029318"))),
            Map.entry("cm", new Factor("length", new BigDecimal("1"))),
            Map.entry("mm", new Factor("length", new BigDecimal("0.1"))),
            Map.entry("in", new Factor("length", new BigDecimal("2.54"))),
            Map.entry("km", new Factor("distance", new BigDecimal("1"))),
            Map.entry("m", new Factor("distance", new BigDecimal("0.001"))),
            Map.entry("mi", new Factor("distance", new BigDecimal("1.609344"))));

    private UnitConversion() {}

    static boolean canConvert(String from, String to) {
        Factor a = FACTORS.get(normalise(from));
        Factor b = FACTORS.get(normalise(to));
        return normalise(from).equals(normalise(to))
                || (a != null && b != null && a.family().equals(b.family()));
    }

    static BigDecimal convert(BigDecimal value, String from, String to) {
        if (value == null || normalise(from).equals(normalise(to))) {
            return value;
        }
        if (!canConvert(from, to)) {
            throw new IllegalArgumentException("Can't convert " + from + " to " + to);
        }
        BigDecimal base = value.multiply(FACTORS.get(normalise(from)).size());
        return base.divide(FACTORS.get(normalise(to)).size(), MathContext.DECIMAL64);
    }

    static String normalise(String unit) {
        String u = unit.strip().toLowerCase(Locale.ROOT);
        return switch (u) {
            case "kgs", "kilo", "kilos", "kilogram", "kilograms" -> "kg";
            case "lbs", "pound", "pounds" -> "lb";
            case "stone" -> "st";
            case "inch", "inches", "\"" -> "in";
            case "centimetre", "centimetres", "centimeter", "centimeters" -> "cm";
            case "miles", "mile" -> "mi";
            case "kilometre", "kilometres", "kilometer", "kilometers" -> "km";
            default -> u;
        };
    }

    private record Factor(String family, BigDecimal size) {}
}
