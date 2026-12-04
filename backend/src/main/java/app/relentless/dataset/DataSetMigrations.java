package app.relentless.dataset;

import app.relentless.common.web.Problems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Brings a saved profile data set up to the current format, one step at a time, so a file saved by
 * an older version of the app still loads after the schema has moved on.
 *
 * <p>When the shape of {@link ProfileDataSet} changes: raise {@link #CURRENT}, add a step to {@link
 * #STEPS} keyed by the old version that rewrites the JSON into the new shape (rename a field, fill a
 * new one, split a section type), and add a sample of the old format under {@code
 * src/test/resources/dataset/} so the test loads it. Database migrations alone need no step: the
 * file is loaded through the services, not into tables.
 */
@Component
class DataSetMigrations {

    static final String KIND = "relentless-profile-dataset";

    /** The format written now. */
    static final int CURRENT = 3;

    /**
     * Step n turns a file of format n into format n + 1. Format 2 adds goals each money month
     * (FR-MON-10), which a format 1 file can't hold, so it loads as it is. Format 3 adds the gym and
     * body weight units (FR-TRN-49); a format 2 file has none, so the profile keeps its own.
     */
    private static final Map<Integer, UnaryOperator<ObjectNode>> STEPS =
            Map.of(1, UnaryOperator.identity(), 2, UnaryOperator.identity());

    private final int current;
    private final Map<Integer, UnaryOperator<ObjectNode>> steps;

    DataSetMigrations() {
        this(CURRENT, STEPS);
    }

    DataSetMigrations(int current, Map<Integer, UnaryOperator<ObjectNode>> steps) {
        this.current = current;
        this.steps = Map.copyOf(steps);
    }

    int current() {
        return current;
    }

    /**
     * @return the file in the current format, and the format it started in
     */
    Upgraded upgrade(JsonNode file) {
        if (!(file instanceof ObjectNode object)
                || !KIND.equals(object.path("kind").asString(""))
                || !object.path("formatVersion").isInt()) {
            throw Problems.badRequest("That file isn't a Relentless profile data set.");
        }
        int from = object.get("formatVersion").intValue();
        if (from > current) {
            throw Problems.badRequest(
                    "That data set was saved by a newer version of Relentless. Update the app first.");
        }
        if (from < 1) {
            throw Problems.badRequest("That file isn't a Relentless profile data set.");
        }
        ObjectNode node = object.deepCopy();
        List<Integer> applied = new ArrayList<>();
        for (int version = from; version < current; version++) {
            UnaryOperator<ObjectNode> step = steps.get(version);
            if (step == null) {
                throw new IllegalStateException("No step from data set format " + version + " to " + (version + 1));
            }
            node = step.apply(node);
            node.put("formatVersion", version + 1);
            applied.add(version);
        }
        return new Upgraded(node, from, !applied.isEmpty());
    }

    record Upgraded(ObjectNode node, int from, boolean migrated) {}
}
