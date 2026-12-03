package app.relentless.training;

import java.time.Instant;
import java.util.UUID;

/**
 * One exercise was merged into another (FR-TRN-02). Sessions from {@code from} on hold sets that
 * now count toward the kept exercise, so their records are worked out again.
 */
record ExerciseMergedEvent(UUID userId, UUID keptId, Instant from) {}
