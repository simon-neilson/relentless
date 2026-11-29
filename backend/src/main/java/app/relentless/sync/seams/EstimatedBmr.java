package app.relentless.sync.seams;

import java.time.LocalDate;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * The engine's Estimated BMR (M6 owns the engine, SPEC §5.3), for working out device active calories
 * on days with no basal metabolic rate record (FR-DEV-06).
 */
public interface EstimatedBmr {

    /** kcal a day, if the engine has an estimate for that date. */
    OptionalDouble kcalPerDay(UUID userId, LocalDate date);
}
