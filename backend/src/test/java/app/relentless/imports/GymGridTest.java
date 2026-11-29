package app.relentless.imports;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.imports.ImportsApi.GridSession;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class GymGridTest {

    private static List<List<String>> grid(String[]... rows) {
        return Arrays.stream(rows).map(List::of).toList();
    }

    @Test
    void sessionHeadingsSplitTheExercisesAndTotalsAreSkipped() {
        List<GridSession> sessions = GymGrid.sessions(
                "Gym",
                grid(
                        new String[] {"", "Week 1", "Week 2", "Week 3"},
                        new String[] {"Push", "", "", ""},
                        new String[] {"Unilateral Bench Machine", "80x8", "82.5x8", ""},
                        new String[] {"Cable flies flat", "20 x 12", "20x12", ""},
                        new String[] {"Push volume", "1840", "1900", ""},
                        new String[] {"Pull", "", "", ""},
                        new String[] {"Iso lateral row", "70kg x 8", "", ""},
                        new String[] {"Offset pull-ups", "", "BWx6", ""},
                        new String[] {"Total", "4,210", "4,380", ""}));

        assertThat(sessions)
                .containsExactly(
                        new GridSession("Push", List.of("Unilateral Bench Machine", "Cable flies flat")),
                        new GridSession("Pull", List.of("Iso lateral row", "Offset pull-ups")));
    }

    @Test
    void aSessionColumnIsCarriedDown() {
        List<GridSession> sessions = GymGrid.sessions(
                "Block 3",
                grid(
                        new String[] {"Session", "Exercise", "Week 1", "Week 2"},
                        new String[] {"Legs", "Leg press", "180x10", "185x10"},
                        new String[] {"", "Hamstring bends", "50x12", ""},
                        new String[] {"Upper", "Machine decline press", "", "70x8"},
                        new String[] {"", "Offset pull-ups", "", ""}));

        assertThat(sessions)
                .containsExactly(
                        new GridSession("Legs", List.of("Leg press", "Hamstring bends")),
                        new GridSession("Upper", List.of("Machine decline press", "Offset pull-ups")));
    }

    @Test
    void aBlockPerSessionNamesItInItsOwnHeaderRow() {
        List<GridSession> sessions = GymGrid.sessions(
                "Gym",
                grid(
                        new String[] {"Lower/Core", "W1", "W2"},
                        new String[] {"Bulgarian Split Squats (smith)", "40x10", "42.5x10"},
                        new String[] {"", "", ""},
                        new String[] {"Upper", "W1", "W2"},
                        new String[] {"Machine decline press", "70x8", "72.5x8"}));

        assertThat(sessions)
                .containsExactly(
                        new GridSession("Lower/Core", List.of("Bulgarian Split Squats (smith)")),
                        new GridSession("Upper", List.of("Machine decline press")));
    }

    @Test
    void withoutHeadingsEverythingIsOneSessionNamedAfterTheSheet() {
        List<GridSession> sessions = GymGrid.sessions(
                "Gym",
                grid(
                        new String[] {"", "Week 1", "Week 2"},
                        new String[] {"Squat", "100x5", "102.5x5"},
                        new String[] {"Bench press", "80x8", "82.5x8"},
                        new String[] {"bench  press", "80x8", ""}));

        assertThat(sessions).containsExactly(new GridSession("Gym", List.of("Squat", "Bench press")));
        assertThat(GymGrid.exercises(sessions)).isEqualTo(2);
    }

    @Test
    void namesAndCountsAreKeptToTrainsLimits() {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"", "Week 1", "Week 2"});
        rows.add(new String[] {"A session with a name much longer than forty characters", "", ""});
        for (int i = 1; i <= 35; i++) {
            rows.add(new String[] {"Exercise number " + i + " " + "x".repeat(i == 1 ? 90 : 0), "50x10", ""});
        }

        List<GridSession> sessions = GymGrid.sessions("Gym", grid(rows.toArray(String[][]::new)));

        GridSession session = sessions.getFirst();
        assertThat(session.name()).hasSizeLessThanOrEqualTo(GymGrid.MAX_SESSION_NAME);
        assertThat(session.exercises()).hasSize(GymGrid.MAX_EXERCISES);
        assertThat(session.exercises().getFirst()).hasSizeLessThanOrEqualTo(GymGrid.MAX_EXERCISE_NAME);
    }

    @Test
    void aGridWithNoNamesHasNoSessions() {
        assertThat(GymGrid.sessions(
                        "Gym", grid(new String[] {"", "Week 1", "Week 2"}, new String[] {"", "80x8", "82.5x8"})))
                .isEmpty();
    }
}
