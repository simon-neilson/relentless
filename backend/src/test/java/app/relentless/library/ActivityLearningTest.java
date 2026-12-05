package app.relentless.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A habitual activity's typical burn is learned from the watch where it exists, else from confirmed estimates (FR-ACT-04). */
class ActivityLearningTest {

    @Test
    void confirmedEstimatesAverageAndWatchDataTakesOver() {
        ActivityItem golf = new ActivityItem(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new LibraryApi.ActivityItemInput(
                        "18 holes, carrying",
                        List.of(),
                        "golf",
                        ActivityBasis.PER_SESSION,
                        new BigDecimal("900"),
                        null,
                        null),
                LearnedFrom.CONFIRMED);

        golf.observe(new BigDecimal("1100"), new BigDecimal("240"), false);
        assertThat(golf.getTypicalActiveKcal()).isEqualByComparingTo("1000");
        assertThat(golf.getSamples()).isEqualTo(2);

        golf.observe(new BigDecimal("1250"), new BigDecimal("250"), true);
        assertThat(golf.getLearnedFrom()).isEqualTo(LearnedFrom.DEVICE);
        assertThat(golf.getTypicalActiveKcal()).isEqualByComparingTo("1250");

        golf.observe(new BigDecimal("600"), null, false);
        assertThat(golf.getTypicalActiveKcal()).isEqualByComparingTo("1250");
    }

    @Test
    void aPerHourActivityLearnsItsRate() {
        ActivityItem mowing = new ActivityItem(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new LibraryApi.ActivityItemInput(
                        "Mowing", List.of(), "mowing", ActivityBasis.PER_HOUR, new BigDecimal("300"), null, null),
                LearnedFrom.EDITED);

        mowing.observe(new BigDecimal("450"), new BigDecimal("90"), false);

        assertThat(mowing.getTypicalActiveKcal()).isEqualByComparingTo("300");
        assertThat(mowing.getLearnedFrom()).isEqualTo(LearnedFrom.CONFIRMED);
    }
}
