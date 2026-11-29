package app.relentless.library;

import app.relentless.common.web.Problems;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Small helpers for the library: phrases, aliases and scaling portions in code (P2, P9). */
final class Library {

    /** Grams or millilitres per unit, for scaling foods given per 100 g or 100 ml. */
    private static final Map<String, BigDecimal> GRAMS = Map.of(
            "g", BigDecimal.ONE,
            "gram", BigDecimal.ONE,
            "grams", BigDecimal.ONE,
            "kg", BigDecimal.valueOf(1000),
            "oz", new BigDecimal("28.3495"));

    private static final Map<String, BigDecimal> MILLILITRES = Map.of(
            "ml", BigDecimal.ONE,
            "l", BigDecimal.valueOf(1000),
            "litre", BigDecimal.valueOf(1000),
            "litres", BigDecimal.valueOf(1000),
            "cup", BigDecimal.valueOf(250),
            "tbsp", BigDecimal.valueOf(15),
            "tsp", BigDecimal.valueOf(5),
            "schooner", BigDecimal.valueOf(425),
            "pint", BigDecimal.valueOf(570),
            "middy", BigDecimal.valueOf(285));

    private Library() {}

    /** A phrase as the estimate cache keys it: lower case, single spaces, no trailing punctuation. */
    static String normalise(String phrase) {
        String text = Normalizer.normalize(phrase, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replace('&', ' ')
                .replaceAll("[\\p{Punct}&&[^%./-]]", " ")
                .replaceAll("\\s+", " ")
                .strip()
                .replaceAll("[.]+$", "");
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    static List<String> cleanAliases(List<String> aliases) {
        if (aliases == null) {
            return List.of();
        }
        return aliases.stream()
                .map(a -> a.strip().toLowerCase(Locale.ROOT))
                .filter(a -> !a.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * How many of a food's basis units a quantity is: 250 g of a per-100 g food is 2.5; two pieces
     * of a per-piece food is 2. One serving when no quantity is given.
     */
    static BigDecimal factor(FoodBasis basis, BigDecimal quantity, String unit) {
        if (quantity == null) {
            return switch (basis) {
                case PER_PIECE, PER_SERVING -> BigDecimal.ONE;
                default -> throw Problems.badRequest("Say how much, in grams or millilitres.");
            };
        }
        String u = unit == null ? null : unit.strip().toLowerCase(Locale.ROOT);
        return switch (basis) {
            case PER_100G ->
                amount(quantity, u == null ? "g" : u, GRAMS, "grams")
                        .divide(BigDecimal.valueOf(100), MathContext.DECIMAL64);
            case PER_100ML ->
                amount(quantity, u == null ? "ml" : u, MILLILITRES, "millilitres")
                        .divide(BigDecimal.valueOf(100), MathContext.DECIMAL64);
            case PER_PIECE, PER_SERVING -> quantity;
        };
    }

    private static BigDecimal amount(BigDecimal quantity, String unit, Map<String, BigDecimal> units, String what) {
        BigDecimal size = units.get(unit);
        if (size == null) {
            throw Problems.badRequest("This food is measured in " + what + ", not " + unit + ".");
        }
        return quantity.multiply(size);
    }

    static BigDecimal times(BigDecimal value, BigDecimal factor, int scale) {
        return value == null ? null : value.multiply(factor).setScale(scale, RoundingMode.HALF_UP);
    }

    static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
