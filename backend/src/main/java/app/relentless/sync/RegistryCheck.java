package app.relentless.sync;

import app.relentless.logging.MeasurementTypeCatalog;
import org.springframework.stereotype.Component;

/**
 * Checks at start-up that every type the registry stores as a measurement is a seeded measurement
 * type, so a mistyped key stops the app from starting rather than failing every sync.
 */
@Component
final class RegistryCheck {

    RegistryCheck(HealthConnectTypes types, MeasurementTypeCatalog catalog) {
        for (DataType type : types.all()) {
            String key = type.measurementType();
            if (key != null && catalog.find(key).isEmpty()) {
                throw new IllegalStateException(HealthConnectTypes.RESOURCE + ": type " + type.key()
                        + " is measurement type " + key + ", which logging/measurement-types.yml doesn't have");
            }
        }
    }
}
