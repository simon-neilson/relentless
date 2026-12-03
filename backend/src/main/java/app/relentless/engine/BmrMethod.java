package app.relentless.engine;

import java.time.LocalDate;
import java.util.NavigableMap;
import java.util.Set;

/**
 * A way of estimating daily energy use excluding logged activity (SPEC §5.3), chosen by {@code
 * bmr.method}. New methods are added as strategies behind this interface, so the preview can compare
 * them (FR-ENG-05).
 */
public interface BmrMethod {

    /** The value of {@code bmr.method} that selects this method. */
    String name();

    /** One point for every date from {@code inputs.from()} to {@code inputs.to()}. */
    NavigableMap<LocalDate, BmrPoint> estimate(BmrInputs inputs, EngineParams params);

    /**
     * The settings only this method reads. Every other {@code bmr.*} setting is shared, so a sheet
     * or the coach can leave out the ones the method in use never looks at.
     */
    default Set<String> ownSettings() {
        return Set.of();
    }
}
