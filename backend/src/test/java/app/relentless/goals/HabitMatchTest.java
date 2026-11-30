package app.relentless.goals;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetOrigin;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetStatus;
import app.relentless.context.targets.TargetsApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which habit some words mean (FR-GOAL-07), with made-up habits. */
class HabitMatchTest {

    private static TargetService.Goal habit(String name, String key) {
        return new TargetService.Goal(target(name, "habit." + key), null, true, Instant.EPOCH);
    }

    private static TargetsApi.Target target(String name, String metric) {
        return new TargetsApi.Target(
                UUID.randomUUID(),
                null,
                "goals_phases",
                null,
                name,
                metric,
                TargetComparator.AT_LEAST,
                BigDecimal.ONE,
                null,
                "days",
                TargetCadence.DAILY,
                null,
                null,
                "",
                TargetStatus.CONFIRMED,
                TargetOrigin.USER,
                1,
                false,
                name,
                Instant.EPOCH);
    }

    private final List<TargetService.Goal> habits = List.of(
            habit("Stretch every day", "stretch"),
            habit("Meditate", "meditate"),
            habit("Morning walk", "walk"),
            habit("Evening walk", "evening_walk"));

    private List<String> find(String words) {
        return HabitMatch.find(words, habits).stream()
                .map(g -> g.target().name())
                .toList();
    }

    @Test
    void everydayWordsFindTheHabit() {
        assertThat(find("did my stretching")).containsExactly("Stretch every day");
        assertThat(find("meditated yesterday")).containsExactly("Meditate");
    }

    @Test
    void anExactNameWins() {
        assertThat(find("morning walk")).containsExactly("Morning walk");
    }

    @Test
    void wordsThatFitTwoHabitsFindBoth() {
        assertThat(find("went for my walk")).containsExactly("Morning walk", "Evening walk");
    }

    @Test
    void wordsThatFitNoneFindNothing() {
        assertThat(find("did my push-ups")).isEmpty();
        assertThat(find("did it today")).isEmpty();
    }
}
