package app.relentless.assistant;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.library.FoodEstimates;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Food numbers shared by logging and correcting: the estimate slot a tool's preparation hands to
 * its run, nutrients read from a tool's input, and the user-bound transaction preparation runs in.
 */
@Component
class FoodNumbers {

    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    FoodNumbers(RowLevelSecurity rowLevelSecurity, TransactionTemplate transactions, JsonMapper json) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /** Whether an item's numbers are to come from the nutritionist or a kept estimate. */
    static boolean needsEstimate(JsonNode item) {
        String from = Inputs.text(item, "numbersFrom");
        return Inputs.id(item, "foodItemId") == null && !"label".equals(from) && !"person".equals(from);
    }

    /** The key a food's estimate is kept under: its food name, or its description without one. */
    static String foodOf(JsonNode item) {
        String food = Inputs.text(item, "food");
        return food == null || food.isBlank() ? Inputs.text(item, "description") : food;
    }

    ObjectNode estimateNode(
            FoodEstimates.Nutrients n, BigDecimal kcal, BigDecimal confidence, List<String> assumptions) {
        ObjectNode slot = json.createObjectNode();
        slot.put("kcal", kcal);
        slot.put("proteinG", n.proteinG());
        slot.put("carbsG", n.carbsG());
        slot.put("fatG", n.fatG());
        slot.put("sugarG", n.sugarG());
        slot.put("fibreG", n.fibreG());
        slot.put("alcoholStd", n.alcoholStd());
        if (confidence != null) {
            slot.put("confidence", confidence);
        }
        slot.set("assumptions", json.valueToTree(assumptions == null ? List.of() : assumptions));
        return slot;
    }

    static FoodEstimates.Nutrients nutrients(JsonNode n) {
        return new FoodEstimates.Nutrients(
                Inputs.number(n, "proteinG"),
                Inputs.number(n, "carbsG"),
                Inputs.number(n, "fatG"),
                Inputs.number(n, "sugarG"),
                Inputs.number(n, "fibreG"),
                Inputs.number(n, "alcoholStd"));
    }

    static FoodEstimates.Nutrients withZeros(FoodEstimates.Nutrients n) {
        return new FoodEstimates.Nutrients(
                n.proteinG(),
                n.carbsG(),
                n.fatG(),
                n.sugarG() == null ? BigDecimal.ZERO : n.sugarG(),
                n.fibreG() == null ? BigDecimal.ZERO : n.fibreG(),
                n.alcoholStd() == null ? BigDecimal.ZERO : n.alcoholStd());
    }

    /** The coach's assumptions about the food and amount, then the nutritionist's, without repeats, at most 10. */
    static List<String> merged(List<String> coach, List<String> nutritionist) {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(coach);
        all.addAll(nutritionist);
        return all.stream().limit(10).toList();
    }

    static BigDecimal scaled(BigDecimal value, BigDecimal factor, int places) {
        return value == null
                ? null
                : value.multiply(factor, java.math.MathContext.DECIMAL64)
                        .setScale(places, java.math.RoundingMode.HALF_EVEN);
    }

    /** Runs work in its own transaction bound to the user, for a tool's preparation. */
    <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
