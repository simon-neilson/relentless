package app.relentless.settings;

import java.util.Set;
import java.util.UUID;

/**
 * Published inside the transaction that changed a user's settings, so features can react before it
 * commits. The calculation engine records each new parameter set (FR-ENG-04).
 *
 * @param keys the settings that were set or reset
 */
public record SettingsChangedEvent(UUID userId, Set<String> keys) {

    public SettingsChangedEvent {
        keys = Set.copyOf(keys);
    }
}
