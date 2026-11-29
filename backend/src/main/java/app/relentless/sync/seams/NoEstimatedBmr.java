package app.relentless.sync.seams;

import java.time.LocalDate;
import java.util.OptionalDouble;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Stands in for M6's Estimated BMR: there is none. Delete this class when M6's {@link EstimatedBmr} lands. */
@Component
class NoEstimatedBmr implements EstimatedBmr {

    @Override
    public OptionalDouble kcalPerDay(UUID userId, LocalDate date) {
        return OptionalDouble.empty();
    }
}
