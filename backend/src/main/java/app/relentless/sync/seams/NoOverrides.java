package app.relentless.sync.seams;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Stands in for M4's overrides: there are none. Delete this class when M4's {@link DeviceOverrides} lands. */
@Component
class NoOverrides implements DeviceOverrides {

    @Override
    public Optional<DeviceOverride> find(UUID userId, LocalDate date, String metric) {
        return Optional.empty();
    }
}
