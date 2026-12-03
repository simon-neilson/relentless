package app.relentless.money;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Places a record in a category (FR-MON-05), in code: the person's rules first, in their order, then
 * the starter words. A rule is the person's own choice, so its category is confirmed; a starter word
 * is only a suggestion, unconfirmed until the person confirms it. Matching uses the cleaned
 * description only (FR-MON-07).
 */
final class MoneyCategoriser {

    /** How a record was placed. */
    enum By {
        RULE,
        WORD
    }

    record Placed(UUID categoryId, boolean confirmed, By by) {}

    /** A rule as matching needs it. */
    record Rule(
            String text,
            @Nullable Long minCents,
            @Nullable Long maxCents,
            @Nullable UUID accountId,
            UUID categoryId) {}

    private record Word(Pattern pattern, UUID categoryId) {}

    private final List<Rule> rules;
    private final List<Word> words;

    /**
     * @param rules the person's rules, in order, for categories still in use
     * @param words each starter key's words
     * @param starters the person's own category for each starter key, for categories still in use
     */
    MoneyCategoriser(List<Rule> rules, Map<String, List<String>> words, Map<String, UUID> starters) {
        this.rules = List.copyOf(rules);
        List<Word> list = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : words.entrySet()) {
            UUID category = starters.get(e.getKey());
            if (category == null) {
                continue;
            }
            for (String word : e.getValue()) {
                list.add(new Word(
                        Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word) + "(?![\\p{L}\\p{N}])"), category));
            }
        }
        this.words = List.copyOf(list);
    }

    /** Where a record goes, or null when nothing places it, so it waits in To review. */
    @Nullable
    Placed place(UUID accountId, long cents, @Nullable String cleanDescription) {
        String text = normal(cleanDescription);
        for (Rule r : rules) {
            if (matches(r, accountId, cents, text)) {
                return new Placed(r.categoryId(), true, By.RULE);
            }
        }
        if (text.isEmpty()) {
            return null;
        }
        Map<UUID, Integer> hits = new HashMap<>();
        UUID first = null;
        for (Word w : words) {
            if (w.pattern().matcher(text).find()) {
                hits.merge(w.categoryId(), 1, Integer::sum);
                if (first == null) {
                    first = w.categoryId();
                }
            }
        }
        // Words pointing two ways aren't a suggestion worth making.
        return hits.size() == 1 && first != null ? new Placed(first, false, By.WORD) : null;
    }

    static boolean matches(Rule r, UUID accountId, long cents, String normalText) {
        UUID ruleAccount = r.accountId();
        Long min = r.minCents();
        Long max = r.maxCents();
        String needle = normal(r.text());
        return !needle.isEmpty()
                && normalText.contains(needle)
                && (ruleAccount == null || ruleAccount.equals(accountId))
                && (min == null || cents >= min)
                && (max == null || cents <= max);
    }

    /** Lower case with spaces tidied, so a rule matches however the bank spaces or cases it. */
    static String normal(@Nullable String text) {
        return text == null
                ? ""
                : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }
}
