package app.relentless.training;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Spots exercises in a library that are likely the same one (FR-TRN-02): their names or aliases
 * have the same words in another order or with other punctuation, such as "Cable row, seated" and
 * "Seated cable row". Nothing is merged: the person chooses.
 */
final class ExerciseDuplicates {

    private ExerciseDuplicates() {}

    /**
     * Groups of two or more exercises that share a name's words.
     *
     * @param names each exercise's name and aliases, in the order to report them
     */
    static List<List<UUID>> groups(Map<UUID, List<String>> names) {
        Map<String, Set<UUID>> byWords = new HashMap<>();
        names.forEach((id, all) -> all.stream()
                .map(ExerciseDuplicates::words)
                .filter(w -> !w.isEmpty())
                .forEach(w ->
                        byWords.computeIfAbsent(w, k -> new LinkedHashSet<>()).add(id)));
        // Exercises that share any name's words are one group, even through a third.
        Map<UUID, UUID> parent = new HashMap<>();
        names.keySet().forEach(id -> parent.put(id, id));
        for (Set<UUID> same : byWords.values()) {
            UUID first = same.iterator().next();
            same.forEach(id -> parent.put(root(parent, id), root(parent, first)));
        }
        Map<UUID, List<UUID>> grouped = new LinkedHashMap<>();
        names.keySet()
                .forEach(id -> grouped.computeIfAbsent(root(parent, id), k -> new ArrayList<>())
                        .add(id));
        return grouped.values().stream().filter(g -> g.size() > 1).toList();
    }

    /** A name's words, lower case and sorted, with punctuation and order set aside. */
    static String words(String name) {
        return Arrays.stream(name.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(w -> !w.isEmpty())
                .sorted()
                .collect(Collectors.joining(" "));
    }

    private static UUID root(Map<UUID, UUID> parent, UUID id) {
        UUID at = id;
        while (!parent.get(at).equals(at)) {
            at = parent.get(at);
        }
        return at;
    }
}
