package app.relentless.context.targets;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A new figure for a goal the coach didn't tag asks to change that goal, not add a second (D78). */
class SameGoalTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID SECTION = UUID.randomUUID();

    private static DerivedTarget target(
            TargetStatus status, String metric, TargetComparator comparator, TargetCadence cadence) {
        var t = new DerivedTarget(UUID.randomUUID(), USER, SECTION, TargetOrigin.COACH, status, 1);
        t.setMeasure(metric, comparator, BigDecimal.TEN, null, "g", cadence);
        return t;
    }

    private static TargetProposal proposal(String metric, TargetComparator comparator, TargetCadence cadence) {
        return new TargetProposal(
                "A goal", metric, comparator, BigDecimal.ONE, null, "g", cadence, null, null, "Made up.");
    }

    @Test
    void theOneConfirmedGoalOnTheSameMeasureIsWhatItChanges() {
        var confirmed = target(TargetStatus.CONFIRMED, "protein_g", TargetComparator.AT_LEAST, TargetCadence.DAILY);
        var existing = List.of(
                confirmed,
                target(TargetStatus.CONFIRMED, "protein_g", TargetComparator.AT_LEAST, TargetCadence.WEEKLY),
                target(TargetStatus.CONFIRMED, "protein_g", TargetComparator.AT_MOST, TargetCadence.DAILY),
                target(TargetStatus.PROPOSED, "protein_g", TargetComparator.AT_LEAST, TargetCadence.DAILY));

        assertThat(TargetService.sameGoal(
                        existing, proposal("protein_g", TargetComparator.AT_LEAST, TargetCadence.DAILY)))
                .isEqualTo(confirmed.getId());
    }

    @Test
    void aNewMeasureOrAChoiceOfTwoChangesNothing() {
        var existing = List.of(
                target(TargetStatus.CONFIRMED, "steps", TargetComparator.AT_LEAST, TargetCadence.DAILY),
                target(TargetStatus.CONFIRMED, "steps", TargetComparator.AT_LEAST, TargetCadence.DAILY));

        assertThat(TargetService.sameGoal(existing, proposal("steps", TargetComparator.AT_LEAST, TargetCadence.DAILY)))
                .isNull();
        assertThat(TargetService.sameGoal(
                        existing, proposal("sleep_h", TargetComparator.AT_LEAST, TargetCadence.DAILY)))
                .isNull();
    }
}
