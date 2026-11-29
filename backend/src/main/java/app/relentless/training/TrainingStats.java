package app.relentless.training;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// INTEGRATION(M6): read training.volume[.<session>|.<exercise>], training.e1rm.<exercise> and workouts.count
// through this interface in the stats service.
/**
 * Training figures for the generic stats service (SPEC §5.5): {@code training.volume},
 * {@code training.volume.<sessionTemplate>}, {@code training.volume.<exercise>} and
 * {@code training.e1rm.<exercise>}. M6 owns the stats service and reads these through this
 * interface. Only days with a finished session appear; a day with none is missing, never zero.
 */
public interface TrainingStats {

    /**
     * Volume per day.
     *
     * @param sessionName only sessions of this name (Push), ignoring case; null for all
     * @param exerciseId only this exercise; null for every exercise
     */
    List<DailyValue> volume(UUID userId, LocalDate from, LocalDate to, String sessionName, UUID exerciseId);

    /** The best estimated one-rep max (Epley) for an exercise each day it was done. */
    List<DailyValue> bestE1rm(UUID userId, UUID exerciseId, LocalDate from, LocalDate to);

    /** Finished sessions per day. */
    List<DailyValue> workouts(UUID userId, LocalDate from, LocalDate to);

    record DailyValue(LocalDate date, BigDecimal value) {}
}
