package app.relentless.stats.source;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Kept day summaries are only as current as the code that summed them. When a file that decides a
 * day's figures changes, someone has to say whether kept days must be summed again.
 */
class DaySummariesVersionTest {

    private static final Path MAIN = Path.of("src/main/java/app/relentless");

    /** The files that decide what a day's kept figures are. */
    static final List<String> SUMMED_BY = List.of(
            "stats/source/EntryTables.java",
            "stats/source/DayContent.java",
            "stats/source/DaySummaryCodec.java",
            "stats/source/DayRecord.java",
            "stats/source/Movement.java",
            "stats/source/Sessions.java",
            "stats/source/NutritionTotals.java",
            "engine/ProvenanceMix.java",
            "logging/OverrideService.java",
            "sessions/SessionRegistry.java");

    /** What those files held when {@link DaySummaries#VERSION} was last looked at. */
    private static final String CHECKED = "9c02ca95e9a9ccc31b21aa63bc61f1713def278e7705668e1884390fbf8c7a07";

    @Test
    void aChangeToHowDaysAreSummedSaysWhetherKeptDaysAreStale() throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (String file : SUMMED_BY) {
            Path path = MAIN.resolve(file);
            assertThat(path)
                    .as("%s moved: update SUMMED_BY in DaySummariesVersionTest to where it is now", file)
                    .exists();
            digest.update(file.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            digest.update(Files.readAllBytes(path));
        }
        String now = HexFormat.of().formatHex(digest.digest());

        assertThat(now).as("""
                        A file that decides a day's kept figures changed (DaySummariesVersionTest.SUMMED_BY).
                        If the change can change any day's figures (what EntryTables.contents adds up, the \
                        rules it calls, the records, or DaySummaryCodec), add one to DaySummaries.VERSION so \
                        every kept day is summed again. Either way, set CHECKED in DaySummariesVersionTest \
                        to %s.""", now).isEqualTo(CHECKED);
    }
}
