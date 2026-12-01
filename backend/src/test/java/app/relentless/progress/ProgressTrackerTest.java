package app.relentless.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProgressTrackerTest {

    private static final List<ProgressStage> STEPS =
            List.of(ProgressStage.READING_ROWS, ProgressStage.BUILDING_DRAFT, ProgressStage.SAVING_DRAFT);

    private final MovableClock clock = new MovableClock();
    private final ProgressTracker tracker = new ProgressTracker(clock);
    private final UUID user = UUID.randomUUID();
    private final UUID token = UUID.randomUUID();

    @Test
    void stepsAreNumberedCountedAndClampedThenFinishedWhenClosed() {
        try (var followed = tracker.follow(user, token, STEPS)) {
            assertThat(tracker.get(user, token))
                    .contains(new RequestProgress(ProgressStage.READING_ROWS, 1, 3, 0, 0, null, false));

            followed.stage(ProgressStage.BUILDING_DRAFT, 40);
            followed.advance(12, "Diet");
            assertThat(tracker.get(user, token))
                    .contains(new RequestProgress(ProgressStage.BUILDING_DRAFT, 2, 3, 12, 40, "Diet", false));

            followed.advance(99);
            assertThat(tracker.get(user, token).orElseThrow().done()).isEqualTo(40);

            followed.stage(ProgressStage.FINISHING, 0);
            assertThat(tracker.get(user, token).orElseThrow().stage())
                    .as("a stage that isn't one of its steps is ignored")
                    .isEqualTo(ProgressStage.BUILDING_DRAFT);
        }
        assertThat(tracker.get(user, token))
                .contains(new RequestProgress(ProgressStage.BUILDING_DRAFT, 2, 3, 40, 40, null, true));
    }

    @Test
    void onlyItsOwnerSeesItAndAnotherUserCantTakeTheToken() {
        tracker.follow(user, token, STEPS).stage(ProgressStage.SAVING_DRAFT, 2);
        UUID other = UUID.randomUUID();
        assertThat(tracker.get(other, token)).isEmpty();

        tracker.follow(other, token, STEPS).stage(ProgressStage.READING_ROWS, 0);
        assertThat(tracker.get(user, token).orElseThrow().stage()).isEqualTo(ProgressStage.SAVING_DRAFT);
    }

    @Test
    void withoutATokenNothingIsKept() {
        try (var followed = tracker.follow(user, null, STEPS)) {
            followed.stage(ProgressStage.BUILDING_DRAFT, 5);
            followed.advance(3);
        }
        assertThat(tracker.get(user, token)).isEmpty();
    }

    @Test
    void oldProgressIsSweptAway() {
        tracker.follow(user, token, STEPS).close();
        clock.advance(ProgressTracker.KEEP.plusMinutes(1));
        tracker.follow(user, UUID.randomUUID(), STEPS);
        assertThat(tracker.get(user, token)).isEmpty();
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2025-03-03T08:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
