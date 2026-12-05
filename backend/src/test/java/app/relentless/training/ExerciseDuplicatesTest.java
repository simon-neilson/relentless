package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Likely duplicates share a name's words, in any order (FR-TRN-02). Made-up names. */
class ExerciseDuplicatesTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();
    private final UUID d = UUID.randomUUID();

    @Test
    void theSameWordsInAnotherOrderOrWithOtherPunctuationAreOneGroup() {
        Map<UUID, List<String>> names = new LinkedHashMap<>();
        names.put(a, List.of("Slope glide press"));
        names.put(b, List.of("Glide slope press"));
        names.put(c, List.of("Glide press"));
        names.put(d, List.of("Press, glide-slope"));

        assertThat(ExerciseDuplicates.groups(names)).containsExactly(List.of(a, b, d));
    }

    @Test
    void anAliasLinksExercisesAndAGroupReachesThroughAThird() {
        Map<UUID, List<String>> names = new LinkedHashMap<>();
        names.put(a, List.of("Row machine", "Seated row"));
        names.put(b, List.of("Row seated", "Low pull"));
        names.put(c, List.of("Pull low"));
        names.put(d, List.of("High pull"));

        assertThat(ExerciseDuplicates.groups(names)).containsExactly(List.of(a, b, c));
    }

    @Test
    void differentWordsAreNotDuplicates() {
        Map<UUID, List<String>> names = new LinkedHashMap<>();
        names.put(a, List.of("Glide press"));
        names.put(b, List.of("Glide presses"));

        assertThat(ExerciseDuplicates.groups(names)).isEmpty();
    }
}
