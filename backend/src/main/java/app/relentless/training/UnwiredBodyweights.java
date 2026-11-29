package app.relentless.training;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

// INTEGRATION(M4): the day's weigh-in from logging measurements (weight).
// INTEGRATION(M6): else the trend weight from engine, per training.bodyweightSource.
/** Stands in for measurements and trend weight until they exist. See {@link Bodyweights}. */
@Component
class UnwiredBodyweights implements Bodyweights {

    @Override
    public Optional<BigDecimal> on(UUID userId, LocalDate date, String source) {
        return Optional.empty();
    }
}
