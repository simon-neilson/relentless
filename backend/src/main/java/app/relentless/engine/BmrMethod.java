package app.relentless.engine;

import java.time.LocalDate;
import java.util.NavigableMap;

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
}
