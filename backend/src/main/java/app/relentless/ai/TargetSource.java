package app.relentless.ai;

import java.util.List;
import java.util.UUID;

/**
 * The person's confirmed derived targets (FR-CTX-06), which follow their context in the prompt
 * (§6.3). "Your coach" provides the bean ({@code context.targets.TargetPromptSource}); without one,
 * there are none.
 */
public interface TargetSource {

    /** One line per confirmed target, such as "Protein at least 180 g a day (from Nutrition)". */
    List<String> confirmedTargets(UUID userId);
}
