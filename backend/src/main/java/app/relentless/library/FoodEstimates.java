package app.relentless.library;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The nutritionist's estimates, kept per food and per unit (FR-FOOD-09), so a food it has estimated
 * once is scaled by the app for any amount, with no AI call: half, double, 300 g after 200 g, two
 * lattes after one. Amounts in g, kg, oz or lb share a per-gram basis, and ml or litres a
 * per-millilitre one; other units (a cup, a piece, a slice) are counts of themselves, and no unit
 * at all is one serving. Claude never does this arithmetic (P2).
 *
 * <p>Called inside a transaction bound to the user.
 */
@Component
public class FoodEstimates {

    /** Nutrition per one unit of a basis, or for an amount. Grams, and standard drinks for alcohol. */
    public record Nutrients(
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd) {}

    /** Kept as {@code PerUnit} where it's per one unit of the basis. */
    public record PerUnit(
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd) {}

    /** An amount as a number of units of a basis: {@code (g, 250)}, {@code (cup, 2)}. */
    public record Amount(String basis, BigDecimal units) {}

    /** A kept estimate scaled to an amount. */
    public record Match(
            UUID id, String description, Nutrients nutrients, BigDecimal confidence, List<String> assumptions) {}

    /** A kept estimate, as search_food_library shows it. */
    public record Known(String food, String basis, String description, BigDecimal kcalPerUnit, int hits) {}

    private static final MathContext MATH = MathContext.DECIMAL64;

    /** Units with a size in grams or millilitres. */
    private static final Map<String, Size> SIZES = Map.ofEntries(
            Map.entry("g", new Size("g", BigDecimal.ONE)),
            Map.entry("gm", new Size("g", BigDecimal.ONE)),
            Map.entry("gram", new Size("g", BigDecimal.ONE)),
            Map.entry("grams", new Size("g", BigDecimal.ONE)),
            Map.entry("kg", new Size("g", new BigDecimal("1000"))),
            Map.entry("kgs", new Size("g", new BigDecimal("1000"))),
            Map.entry("kilo", new Size("g", new BigDecimal("1000"))),
            Map.entry("kilos", new Size("g", new BigDecimal("1000"))),
            Map.entry("kilogram", new Size("g", new BigDecimal("1000"))),
            Map.entry("kilograms", new Size("g", new BigDecimal("1000"))),
            Map.entry("oz", new Size("g", new BigDecimal("28.349523125"))),
            Map.entry("ounce", new Size("g", new BigDecimal("28.349523125"))),
            Map.entry("ounces", new Size("g", new BigDecimal("28.349523125"))),
            Map.entry("lb", new Size("g", new BigDecimal("453.59237"))),
            Map.entry("lbs", new Size("g", new BigDecimal("453.59237"))),
            Map.entry("ml", new Size("ml", BigDecimal.ONE)),
            Map.entry("millilitre", new Size("ml", BigDecimal.ONE)),
            Map.entry("millilitres", new Size("ml", BigDecimal.ONE)),
            Map.entry("milliliter", new Size("ml", BigDecimal.ONE)),
            Map.entry("milliliters", new Size("ml", BigDecimal.ONE)),
            Map.entry("cl", new Size("ml", BigDecimal.TEN)),
            Map.entry("l", new Size("ml", new BigDecimal("1000"))),
            Map.entry("litre", new Size("ml", new BigDecimal("1000"))),
            Map.entry("litres", new Size("ml", new BigDecimal("1000"))),
            Map.entry("liter", new Size("ml", new BigDecimal("1000"))),
            Map.entry("liters", new Size("ml", new BigDecimal("1000"))));

    private record Size(String basis, BigDecimal size) {}

    private final FoodEstimateRepository estimates;
    private final Clock clock;

    FoodEstimates(FoodEstimateRepository estimates, Clock clock) {
        this.estimates = estimates;
        this.clock = clock;
    }

    /** The kept estimate for this food, scaled to the amount; empty if there's none for its basis. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<Match> find(UUID userId, String food, BigDecimal quantity, String unit) {
        String key = key(food);
        Optional<Amount> amount = amount(quantity, unit);
        if (key.isEmpty() || amount.isEmpty()) {
            return Optional.empty();
        }
        return estimates
                .findByUserIdAndFoodNormalisedAndBasis(userId, key, amount.get().basis())
                .map(e -> new Match(
                        e.getId(),
                        e.getDescription(),
                        times(e.perUnit(), amount.get().units()),
                        e.getConfidence(),
                        e.getAssumptions()));
    }

    /** Keeps the nutritionist's estimate for an amount of a food, replacing an earlier one for its basis. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void remember(
            UUID userId,
            String food,
            String description,
            BigDecimal quantity,
            String unit,
            Nutrients total,
            BigDecimal confidence,
            List<String> assumptions,
            String model) {
        String key = key(food);
        Optional<Amount> amount = amount(quantity, unit);
        if (key.isEmpty() || amount.isEmpty()) {
            return;
        }
        BigDecimal units = amount.get().units();
        PerUnit perUnit = new PerUnit(
                per(total.proteinG(), units),
                per(total.carbsG(), units),
                per(total.fatG(), units),
                per(total.sugarG(), units),
                per(total.fibreG(), units),
                per(total.alcoholStd(), units));
        FoodEstimate estimate = estimates
                .findByUserIdAndFoodNormalisedAndBasis(userId, key, amount.get().basis())
                .orElseGet(() -> new FoodEstimate(
                        UUID.randomUUID(), userId, key, amount.get().basis()));
        estimate.set(clip(description, 200), perUnit, confidence, assumptions, model);
        estimates.saveAndFlush(estimate);
    }

    /** Counts a reuse. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void hit(UUID userId, UUID id) {
        estimates.findById(id).ifPresent(e -> e.hit(clock.instant()));
    }

    /** Kept estimates whose food contains the query, most used first. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<Known> search(UUID userId, String query, java.util.function.Function<PerUnit, BigDecimal> kcal) {
        String fragment = key(query == null ? "" : query);
        if (fragment.length() < 2) {
            return List.of();
        }
        return estimates.findTop20ByUserIdAndFoodNormalisedContainingOrderByHitsDesc(userId, fragment).stream()
                .limit(5)
                .map(e -> new Known(
                        e.getFoodNormalised(), e.getBasis(), e.getDescription(), kcal.apply(e.perUnit()), e.getHits()))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        return estimates.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .<Map<String, Object>>map(e -> {
                    Map<String, Object> out = new java.util.LinkedHashMap<>();
                    out.put("food", e.getFoodNormalised());
                    out.put("basis", e.getBasis());
                    out.put("description", e.getDescription());
                    out.put("perUnit", e.perUnit());
                    out.put("confidence", e.getConfidence());
                    out.put("assumptions", e.getAssumptions());
                    out.put("model", e.getModel());
                    out.put("hits", e.getHits());
                    out.put("lastHitAt", e.getLastHitAt());
                    return out;
                })
                .toList();
    }

    /**
     * The key a food is kept under: its name in lower case, without punctuation, a leading article
     * or count ("a", "2"), or a plural ending, so "Flat whites" and "a flat white" match.
     */
    static String key(String food) {
        if (food == null) {
            return "";
        }
        String text = Library.normalise(food)
                .replaceAll("[.%/-]", " ")
                .replaceAll("\\s+", " ")
                .strip();
        text = text.replaceFirst("^(a|an|the|one|some|\\d+(\\.\\d+)?)\\s+", "");
        StringBuilder out = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(singular(word));
        }
        text = out.toString();
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    /**
     * Whether the person's words name the food: some word of its name, of three letters or more,
     * is among theirs, plurals allowed ("lattes" names "latte").
     */
    public static boolean mentions(String said, String food) {
        java.util.Set<String> words = new java.util.HashSet<>();
        for (String w : key(said).split(" ")) {
            words.add(singular(w));
        }
        for (String w : key(food).split(" ")) {
            if (w.length() >= 3 && words.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static String singular(String word) {
        if (word.length() <= 3 || !word.chars().allMatch(Character::isLetter)) {
            return word;
        }
        if (word.endsWith("ches") || word.endsWith("shes") || word.endsWith("sses") || word.endsWith("xes")) {
            return word.substring(0, word.length() - 2);
        }
        if (word.endsWith("ies") && word.length() > 4) {
            return word.substring(0, word.length() - 3) + "y";
        }
        if (word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") && !word.endsWith("is")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }

    /** An amount as units of its basis; empty when it has no size, such as zero. */
    public static Optional<Amount> amountOf(BigDecimal quantity, String unit) {
        return amount(quantity, unit);
    }

    static Optional<Amount> amount(BigDecimal quantity, String unit) {
        BigDecimal q = quantity == null ? BigDecimal.ONE : quantity;
        if (q.signum() <= 0) {
            return Optional.empty();
        }
        String u = unit == null || unit.isBlank() ? "serving" : unit.strip().toLowerCase(Locale.ROOT);
        Size size = SIZES.get(u);
        if (size != null) {
            return Optional.of(new Amount(size.basis(), q.multiply(size.size(), MATH)));
        }
        String count = key(u);
        return count.isEmpty() || count.length() > 30 ? Optional.empty() : Optional.of(new Amount(count, q));
    }

    private static BigDecimal per(BigDecimal total, BigDecimal units) {
        return (total == null ? BigDecimal.ZERO : total).divide(units, MATH).setScale(6, RoundingMode.HALF_EVEN);
    }

    private static Nutrients times(PerUnit p, BigDecimal units) {
        return new Nutrients(
                grams(p.proteinG(), units),
                grams(p.carbsG(), units),
                grams(p.fatG(), units),
                grams(p.sugarG(), units),
                grams(p.fibreG(), units),
                p.alcoholStd().multiply(units, MATH).setScale(2, RoundingMode.HALF_EVEN));
    }

    private static BigDecimal grams(BigDecimal perUnit, BigDecimal units) {
        return perUnit.multiply(units, MATH).setScale(1, RoundingMode.HALF_EVEN);
    }

    private static String clip(String text, int max) {
        String t = text == null || text.isBlank() ? "food" : text.strip();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
