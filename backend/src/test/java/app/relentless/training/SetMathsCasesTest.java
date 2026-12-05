package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The session overview's set maths (SPEC §5.6) against the cases the phone's offline overview runs
 * too ({@code testdata/set_maths.json}), so the figures on screen don't change when the server
 * answers. Worked as {@link WorkoutOverview} works them: a set's change and the pace only for a set
 * that counts and has a counterpart last time.
 */
class SetMathsCasesTest {

    private static final Path CASES = Path.of("../testdata/set_maths.json");

    static Stream<Arguments> cases() throws IOException {
        JsonNode root = JsonMapper.builder().build().readTree(Files.readString(CASES));
        return root.get("cases")
                .valueStream()
                .map(c -> Arguments.of(c.get("name").stringValue(), c));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void theOverviewMatchesTheSharedCase(String name, JsonNode c) {
        List<TrainingMaths.Figures> logged = new ArrayList<>();
        List<TrainingMaths.Pair> pairs = new ArrayList<>();
        List<BigDecimal> changes = new ArrayList<>();
        int setsDone = 0;
        for (JsonNode set : c.get("sets").values()) {
            SetKind kind = SetKind.valueOf(set.get("kind").stringValue());
            TrainingMaths.Figures today = figures(set, kind);
            logged.add(today);
            JsonNode last = set.get("last");
            BigDecimal change = null;
            if (kind.counts() && !last.isNull()) {
                TrainingMaths.Figures before = figures(last, SetKind.WORKING);
                pairs.add(new TrainingMaths.Pair(today, before));
                change = TrainingMaths.kg(today.volume().subtract(before.volume()));
            }
            changes.add(change);
            if (kind.counts()) {
                setsDone++;
            }
        }
        BigDecimal volume = TrainingMaths.kg(TrainingMaths.volume(logged));
        TrainingMaths.Pace pace = TrainingMaths.pace(pairs);
        JsonNode previous = c.get("previousVolume");

        JsonNode expected = c.get("expected");
        assertThat(volume).isEqualByComparingTo(expected.get("volume").decimalValue());
        assertThat(setsDone).isEqualTo(expected.get("setsDone").intValue());
        List<BigDecimal> wanted = new ArrayList<>();
        expected.get("volumeChanges").values().forEach(v -> wanted.add(v.isNull() ? null : v.decimalValue()));
        assertThat(changes).usingElementComparator(SetMathsCasesTest::compare).isEqualTo(wanted);
        JsonNode wantedPace = expected.get("pace");
        assertThat(TrainingMaths.kg(pace.today()))
                .isEqualByComparingTo(wantedPace.get("today").decimalValue());
        assertThat(TrainingMaths.kg(pace.last()))
                .isEqualByComparingTo(wantedPace.get("last").decimalValue());
        Double percent = TrainingMaths.percent(pace.change());
        if (wantedPace.get("percent").isNull()) {
            assertThat(percent).isNull();
        } else {
            assertThat(percent).isEqualTo(wantedPace.get("percent").doubleValue());
        }
        boolean beatPrevious = !previous.isNull() && volume.compareTo(previous.decimalValue()) > 0;
        assertThat(beatPrevious).isEqualTo(expected.get("beatPrevious").booleanValue());
    }

    private static TrainingMaths.Figures figures(JsonNode set, SetKind kind) {
        return new TrainingMaths.Figures(
                set.get("counted").decimalValue(), set.get("reps").intValue(), kind);
    }

    private static int compare(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b ? 0 : 1;
        }
        return a.compareTo(b);
    }
}
