package app.relentless.sync;

import app.relentless.sync.seams.DeviceOverride;
import app.relentless.sync.seams.DeviceOverrides;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Overrides in memory, standing in for M4's in tests. */
@Primary
@Component
public class FakeOverrides implements DeviceOverrides {

    private final Map<String, DeviceOverride> overrides = new ConcurrentHashMap<>();

    public void set(UUID userId, LocalDate date, String metric, DeviceOverride override) {
        overrides.put(userId + "/" + date + "/" + metric, override);
    }

    public void remove(UUID userId, LocalDate date, String metric) {
        overrides.remove(userId + "/" + date + "/" + metric);
    }

    @Override
    public Optional<DeviceOverride> find(UUID userId, LocalDate date, String metric) {
        return Optional.ofNullable(overrides.get(userId + "/" + date + "/" + metric));
    }
}
