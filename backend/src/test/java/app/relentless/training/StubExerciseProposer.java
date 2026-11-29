package app.relentless.training;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Stands in for Claude in tests: returns the proposals a test has set, and records what it was
 * asked. Never calls the API.
 */
@Component
@Primary
public class StubExerciseProposer implements ExerciseProposer {

    private final List<Proposal> proposals = new CopyOnWriteArrayList<>();
    private final List<List<Named>> asked = new CopyOnWriteArrayList<>();

    @Override
    public List<Proposal> propose(UUID userId, List<Named> exercises, List<String> muscleKeys) {
        asked.add(List.copyOf(exercises));
        return new ArrayList<>(proposals);
    }

    void reset(List<Proposal> next) {
        proposals.clear();
        proposals.addAll(next);
        asked.clear();
    }

    List<List<Named>> asked() {
        return asked;
    }
}
