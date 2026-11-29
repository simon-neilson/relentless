package app.relentless.training;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Proposes equipment, muscles, a weight rule and a weight step for exercises named in a gym log
 * (FR-TRN-02, FR-TRN-22). The user confirms every proposal.
 */
public interface ExerciseProposer {

    /**
     * @param userId whose import this is, for their AI settings, budget and usage ledger
     * @param exercises the names to propose for, with the session each came from
     * @param muscleKeys the muscle keys a proposal may use
     * @return one proposal per name it could place; names left out get plain defaults
     */
    List<Proposal> propose(UUID userId, List<Named> exercises, List<String> muscleKeys);

    record Named(String name, String session) {}

    /**
     * @param baseLoad the fixed base in kg, for {@code BASE_PLUS}; null otherwise
     */
    record Proposal(
            String name,
            Equipment equipment,
            WeightRule weightRule,
            BigDecimal baseLoad,
            BigDecimal weightStep,
            List<String> primaryMuscles,
            List<String> secondaryMuscles) {}
}
