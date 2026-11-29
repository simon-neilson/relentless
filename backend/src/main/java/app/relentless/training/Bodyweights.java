package app.relentless.training;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * The bodyweight to count bodyweight-based sets with (FR-TRN-22): that day's weigh-in, else the
 * latest trend weight, following {@code training.bodyweightSource}.
 *
 * <p>{@link LoggedBodyweights} reads the weigh-ins and the engine's trend. With neither, the app
 * sends the bodyweight with the set. Calls run inside a transaction bound to the user.
 */
public interface Bodyweights {

    /**
     * @param source {@code dayWeighInElseTrend} or {@code trend}
     */
    Optional<BigDecimal> on(UUID userId, LocalDate date, String source);
}
