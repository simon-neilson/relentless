package app.relentless.goals;

import java.util.List;
import java.util.UUID;

/**
 * The parts of a goal made of several, such as a budget's category limits (FR-MON-11): each has
 * its own figure and target, judged by the same rule as the goal, and shown under it. Features that
 * own such a goal supply them; a goal with none has none.
 */
public interface GoalParts {

    /**
     * One part.
     *
     * @param metric the stats metric its figure reads
     * @param target its own target, in the goal's unit
     */
    record Part(String name, String metric, double target) {}

    /** The goal's parts, in order; none when the metric isn't one of this feature's. */
    List<Part> parts(UUID userId, String metric);
}
