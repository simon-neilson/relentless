package app.relentless.goals;

import app.relentless.context.targets.TargetService;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which habit goal some words mean ("did my stretching" is "Stretch every day"), for {@code
 * tick_habit} (FR-GOAL-07). An exact name wins; otherwise every habit that shares a word with them,
 * by its stem, so the coach can ask when there's more than one.
 */
public final class HabitMatch {

    private static final Set<String> FILLER = Set.of(
            "a",
            "an",
            "the",
            "my",
            "i",
            "did",
            "do",
            "done",
            "have",
            "had",
            "today",
            "yesterday",
            "every",
            "each",
            "day",
            "days",
            "daily",
            "week",
            "weekly",
            "times",
            "time",
            "habit",
            "and",
            "of",
            "for",
            "to",
            "some",
            "just",
            "went",
            "go",
            "got",
            "ticked",
            "tick",
            "off");

    private HabitMatch() {}

    public static List<TargetService.Goal> find(String words, List<TargetService.Goal> habits) {
        String asked = words.toLowerCase(Locale.ROOT).trim();
        List<TargetService.Goal> exact = habits.stream()
                .filter(h -> h.target().name().toLowerCase(Locale.ROOT).trim().equals(asked))
                .toList();
        if (!exact.isEmpty()) {
            return exact;
        }
        Set<String> wanted = stems(asked);
        if (wanted.isEmpty()) {
            return List.of();
        }
        return habits.stream()
                .filter(h -> {
                    Set<String> has = stems(h.target().name());
                    has.addAll(stems(h.target().metric().replace("habit.", "").replace('_', ' ')));
                    return has.stream().anyMatch(wanted::contains);
                })
                .toList();
    }

    static Set<String> stems(String text) {
        Set<String> out = new HashSet<>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (word.isBlank() || FILLER.contains(word)) {
                continue;
            }
            out.add(stem(word));
        }
        return out;
    }

    /** A rough stem: stretching, stretched and stretches are all "stretch"; running is "run". */
    static String stem(String word) {
        String root = word;
        for (String ending : List.of("ing", "ed", "es", "s")) {
            if (word.length() > ending.length() + 2 && word.endsWith(ending)) {
                root = word.substring(0, word.length() - ending.length());
                break;
            }
        }
        // Both sides go the same way: run and running, call and called, meditate and meditated.
        if (root.length() > 2 && root.charAt(root.length() - 1) == root.charAt(root.length() - 2)) {
            root = root.substring(0, root.length() - 1);
        }
        return root.length() > 3 && root.endsWith("e") ? root.substring(0, root.length() - 1) : root;
    }
}
