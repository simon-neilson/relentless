package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.number;

import app.relentless.ai.ToolCall;
import app.relentless.logging.EntriesApi;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * How the assistant words a change for the processed card, the toast and Undo (FR-FOOD-10):
 * "Flat white at 9:10 am", "potato chips 80 g → 100 g (+108 kcal)".
 */
final class EntryWords {

    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("en-AU"));
    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("en-AU"));

    private EntryWords() {}

    /**
     * What a correction changed, for the processed card and the toast (FR-FOOD-10): "potato chips
     * 80 g → 100 g (+108 kcal)", "latte 120 → 90 kcal" or "beer moved to Mon 30 Nov".
     */
    static String changes(List<EntriesApi.Entry> before, List<EntriesApi.Entry> after) {
        Map<UUID, EntriesApi.Entry> was = new LinkedHashMap<>();
        before.forEach(e -> was.put(e.id(), e));
        List<String> parts = new ArrayList<>();
        for (EntriesApi.Entry now : after) {
            EntriesApi.Entry then = was.get(now.id());
            parts.add(then == null ? now.description() : change(then, now));
        }
        return parts.size() <= 3
                ? String.join(", ", parts)
                : String.join(", ", parts.subList(0, 3)) + " and " + (parts.size() - 3) + " more";
    }

    private static String change(EntriesApi.Entry then, EntriesApi.Entry now) {
        if (now.food() != null && then.food() != null) {
            String from = amount(then.food().quantity(), then.food().unit());
            String to = amount(now.food().quantity(), now.food().unit());
            BigDecimal kcalThen = then.food().kcal();
            BigDecimal kcalNow = now.food().kcal();
            boolean kcalChanged = kcalThen != null && kcalNow != null && kcalThen.compareTo(kcalNow) != 0;
            if (!from.equals(to) && !to.isEmpty()) {
                String text = withoutAmounts(now.description(), from, to)
                        + (from.isEmpty() ? " → " : " " + from + " → ")
                        + to;
                if (kcalChanged) {
                    BigDecimal delta = kcalNow.subtract(kcalThen).setScale(0, java.math.RoundingMode.HALF_EVEN);
                    text += " (" + (delta.signum() >= 0 ? "+" : "−")
                            + delta.abs().toPlainString() + " kcal)";
                }
                return text;
            }
            if (kcalChanged) {
                return now.description() + " " + kcalThen.setScale(0, java.math.RoundingMode.HALF_EVEN) + " → "
                        + kcalNow.setScale(0, java.math.RoundingMode.HALF_EVEN) + " kcal";
            }
        }
        if (!now.occurredOn().equals(then.occurredOn())) {
            return now.description() + " moved to " + DAY.format(now.occurredOn());
        }
        if (now.time() != null && !now.time().equals(then.time())) {
            return now.description() + " to " + TIME.format(now.time()).toLowerCase(Locale.ROOT);
        }
        return now.description();
    }

    /** "80 g", "2", or empty with no quantity. */
    private static String amount(BigDecimal quantity, String unit) {
        if (quantity == null) {
            return "";
        }
        String number = quantity.stripTrailingZeros().toPlainString();
        return unit == null || unit.isBlank() ? number : number + " " + unit.strip();
    }

    /**
     * The description with its amount brought up to date ("80 g potato chips" → "100 g potato
     * chips"), when the amount changed and the description says the old one; otherwise null, so it
     * stays as it is.
     */
    static String withNewAmount(EntriesApi.Entry entry, BigDecimal quantity, String unit) {
        if (entry.food() == null || entry.food().quantity() == null) {
            return null;
        }
        String from = amount(entry.food().quantity(), entry.food().unit());
        String to = amount(quantity, unit != null ? unit : entry.food().unit());
        java.util.regex.Matcher m = amountPattern(from).matcher(entry.description());
        if (from.equals(to) || !m.find()) {
            return null;
        }
        return entry.description().substring(0, m.start())
                + to
                + entry.description().substring(m.end());
    }

    /** An amount like "80 g" in a description, with or without the space, not inside another number. */
    private static java.util.regex.Pattern amountPattern(String amount) {
        return java.util.regex.Pattern.compile(
                "(?<![\\d.])" + java.util.regex.Pattern.quote(amount).replace(" ", "\\E\\s*\\Q") + "(?![a-z\\d])",
                java.util.regex.Pattern.CASE_INSENSITIVE);
    }

    /** "80 g potato chips" → "potato chips", so the amounts aren't said twice. */
    static String withoutAmounts(String description, String... amounts) {
        String text = description;
        for (String a : amounts) {
            if (a.isEmpty()) {
                continue;
            }
            text = amountPattern(a).matcher(text).replaceAll(" ");
        }
        text = text.replaceAll("\\s+", " ")
                .replaceAll("^[\\s,·–-]*(?:of\\s+)?", "")
                .replaceAll("[\\s,·–-]+$", "")
                .strip();
        return text.isEmpty() ? description : text;
    }

    /** "Flat white, Banana at 9:10 am", with the day when it isn't the current one. */
    static String summary(ToolCall call, List<EntriesApi.Entry> logged) {
        List<String> names = logged.stream().map(EntriesApi.Entry::description).toList();
        String what = names.size() <= 3
                ? String.join(", ", names)
                : String.join(", ", names.subList(0, 3)) + " and " + (names.size() - 3) + " more";
        StringBuilder text = new StringBuilder(what);
        if (!logged.isEmpty()) {
            EntriesApi.Entry first = logged.getFirst();
            if (first.time() != null) {
                text.append(" at ").append(TIME.format(first.time()).toLowerCase(Locale.ROOT));
            }
            if (!first.occurredOn().equals(call.day())) {
                text.append(" on ").append(DAY.format(first.occurredOn()));
            }
        }
        return text.toString();
    }
}
