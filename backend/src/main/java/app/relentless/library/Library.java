package app.relentless.library;

import app.relentless.common.web.Problems;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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

    /** Whether a unit names a serving rather than a count of something or a measure. */
    static boolean isServing(String unit) {
        return unit != null && SERVINGS.contains(unit.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * A food per 100 g or per 100 ml in grams or millilitres: the amount a quantity in a weight or
     * volume unit comes to, for its standard serve (FR-FOOD-05, D76). Null for any other basis.
     */
    static BigDecimal measured(FoodBasis basis, BigDecimal quantity, String unit) {
        if (quantity == null || (basis != FoodBasis.PER_100G && basis != FoodBasis.PER_100ML)) {
            return null;
        }
        return factor(basis, quantity, unit).multiply(BigDecimal.valueOf(100)).setScale(1, RoundingMode.HALF_UP);
    }

    /** Units that name a serving rather than a count of something. */
    private static final Set<String> SERVINGS = Set.of("serving", "servings", "serve", "serves", "portion", "portions");

    /**
     * The basis a logged amount is saved under (FR-FOOD-05): per 100 g for a weight, per 100 ml
     * for a volume, per one of a count unit (a slice, an egg, or no unit), and per serving for a
     * serving or no amount at all.
     */
    static FoodBasis basisFor(BigDecimal quantity, String unit) {
        if (quantity == null || quantity.signum() <= 0) {
            return FoodBasis.PER_SERVING;
        }
        String u = unit == null ? "" : unit.strip().toLowerCase(Locale.ROOT);
        if (GRAMS.containsKey(u)) {
            return FoodBasis.PER_100G;
        }
        if (MILLILITRES.containsKey(u)) {
            return FoodBasis.PER_100ML;
        }
        return SERVINGS.contains(u) ? FoodBasis.PER_SERVING : FoodBasis.PER_PIECE;
    }

    /**
     * Whether an amount can be scaled against a food of this basis: grams against per 100 g,
     * millilitres against per 100 ml, and anything against per piece or per serving.
     */
    static boolean fits(FoodBasis basis, BigDecimal quantity, String unit) {
        return switch (basis) {
            case PER_100G -> basisFor(quantity, unit) == FoodBasis.PER_100G;
            case PER_100ML -> basisFor(quantity, unit) == FoodBasis.PER_100ML;
            case PER_PIECE, PER_SERVING -> {
                FoodBasis b = basisFor(quantity, unit);
                yield b != FoodBasis.PER_100G && b != FoodBasis.PER_100ML;
            }
        };
    }

    /**
     * A logged food's name without its own amount, so the same food groups whatever was eaten:
     * "80 g potato chips", "potato chips, 100 g" and "2 × potato chips" are all "potato chips".
     */
    static String foodName(String description, BigDecimal quantity, String unit) {
        if (description == null) {
            return "";
        }
        String text = description;
        if (quantity != null) {
            String number = plain(quantity).toPlainString();
            String u = unit == null ? "" : unit.strip();
            String amount = u.isEmpty()
                    ? Pattern.quote(number)
                    : Pattern.quote(number) + "\\s*" + Pattern.quote(u) + "(?:s|es)?";
            String without = Pattern.compile("(?<![\\d.])" + amount + "(?![a-z\\d])", Pattern.CASE_INSENSITIVE)
                    .matcher(text)
                    .replaceFirst(" ");
            if (without.equals(text)) {
                // "2 × Egg" says the count without its unit: a bare number at either end.
                String bare = Pattern.quote(number);
                without = text.replaceFirst("^\\s*" + bare + "(?![\\d.%])", " ")
                        .replaceFirst("(?<![\\d.])" + bare + "\\s*$", " ");
            }
            text = without;
        }
        text = text.replaceAll("\\s+", " ")
                .replaceAll("^(?:[\\s,\u00b7\u2013-]|\u00d7|x(?=\\s))*(?:of\\s+)?", "")
                .replaceAll("[\\s,\u00b7\u2013\u00d7-]+$", "")
                .strip();
        return text.isEmpty() ? description.strip() : text;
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
