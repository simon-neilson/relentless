package app.relentless.stats;

import app.relentless.logging.MeasurementTypeCatalog;
import org.springframework.stereotype.Component;

/**
 * Checks at start-up that the estimate equations load and name seeded measurement types, so a
 * mistyped key stops the app from starting rather than failing every estimate (FR-MEAS-06).
 */
@Component
final class EstimateCheck {

    EstimateCheck(MeasurementTypeCatalog types) {
        EstimateService.check(EstimateCatalog.standard(), types);
    }
}
