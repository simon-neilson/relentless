package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Only the sharing feature binds a transaction to a share, where a manager reads another person's
 * data (FR-SHR-07, D74). Anything else that tries fails the build here.
 */
class ShareBindingArchitectureTest {

    private static final Path MAIN = Path.of("src/main/java/app/relentless");
    private static final Path SHARING = MAIN.resolve("sharing");
    private static final Path ITSELF = MAIN.resolve("common/db/RowLevelSecurity.java");

    @Test
    void onlyTheSharingFeatureBindsAShare() throws IOException {
        assertThat(callers("bindShare(")).isNotEmpty().allMatch(path -> path.startsWith(SHARING));
        assertThat(callers("shareCoversUntyped(")).allMatch(path -> path.startsWith(SHARING));
        assertThat(callers("leaveShare(")).allMatch(path -> path.startsWith(SHARING));
    }

    private static List<Path> callers(String call) throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            return files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.equals(ITSELF))
                    .filter(path -> read(path).contains("." + call))
                    .toList();
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
