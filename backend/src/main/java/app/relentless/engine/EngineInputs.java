package app.relentless.engine;

import java.util.List;

/**
 * Everything the energy model reads for one user.
 *
 * @param days each day's energy inputs, at most one per date; dates that aren't here are unlogged
 * @param weighIns weight readings, any number per day
 */
public record EngineInputs(List<DayInput> days, List<Reading> weighIns, BodyProfile profile) {

    public EngineInputs {
        days = List.copyOf(days);
        weighIns = List.copyOf(weighIns);
    }
}
