package app.relentless.context.targets;

import app.relentless.ai.TargetSource;
import app.relentless.context.UserToday;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Gives the AI core's prompts the person's confirmed derived targets (FR-CTX-06, SPEC §6.3): those
 * that apply today in their time zone, one line each, from sections that are still active.
 */
@Component
class TargetPromptSource implements TargetSource {

    private final TargetService targets;
    private final UserToday today;

    TargetPromptSource(TargetService targets, UserToday today) {
        this.targets = targets;
        this.today = today;
    }

    @Override
    public List<String> confirmedTargets(UUID userId) {
        return targets.confirmedLines(userId, today.dateBound(userId));
    }
}
