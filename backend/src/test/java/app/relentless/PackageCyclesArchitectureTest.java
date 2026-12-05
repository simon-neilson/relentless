package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * No new pair of feature packages that depend on each other (code review of 5 Dec 2026, concern
 * 12). The pairs there were then are frozen in {@code architecture/package-cycles.txt}; a new one
 * fails here, and so does a frozen one that's gone, so the list is kept to what's left.
 *
 * <p>A dependency is any mention of another package's class, imported or written out in full.
 */
class PackageCyclesArchitectureTest {

    private static final Path MAIN = Path.of("src/main/java/app/relentless");
    private static final Path FROZEN = Path.of("src/test/resources/architecture/package-cycles.txt");
    private static final Pattern MENTION = Pattern.compile("app\\.relentless\\.([a-z0-9]+)\\.");

    @Test
    void noNewPairOfPackagesDependsOnEachOther() throws IOException {
        Set<String> found = mutualPairs();
        Set<String> frozen = new TreeSet<>();
        for (String line : Files.readAllLines(FROZEN)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                frozen.add(line.strip());
            }
        }

        assertThat(found)
                .as("Packages that now depend on each other. Break the cycle: move what both need"
                        + " into one of them, or into common")
                .isSubsetOf(frozen);
        assertThat(frozen)
                .as("Cycles that are gone: take them out of " + FROZEN)
                .isSubsetOf(found);
    }

    private static Set<String> mutualPairs() throws IOException {
        Map<String, Set<String>> deps = new HashMap<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> MAIN.relativize(path).getNameCount() > 1)
                    .forEach(path -> {
                        String own = MAIN.relativize(path).getName(0).toString();
                        Matcher m = MENTION.matcher(read(path));
                        while (m.find()) {
                            if (!m.group(1).equals(own)) {
                                deps.computeIfAbsent(own, k -> new HashSet<>()).add(m.group(1));
                            }
                        }
                    });
        }
        Set<String> pairs = new TreeSet<>();
        deps.forEach((a, uses) -> uses.forEach(b -> {
            if (a.compareTo(b) < 0 && deps.getOrDefault(b, Set.of()).contains(a)) {
                pairs.add(a + " " + b);
            }
        }));
        return pairs;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
