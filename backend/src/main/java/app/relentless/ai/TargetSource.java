package app.relentless.ai;

import java.util.List;
import java.util.UUID;

/**
 * The person's confirmed derived targets (FR-CTX-06), which follow their context in the prompt
 * (§6.3). Derived targets belong to "Your coach" (M3) and aren't built yet; until they are, there
 * are none. M3 provides an implementation as a bean.
 */
// INTEGRATION(M3): provide a TargetSource bean that returns confirmed derived targets (FR-CTX-06).
public interface TargetSource {

    /** One line per confirmed target, such as "Protein at least 180 g a day (from Nutrition)". */
    List<String> confirmedTargets(UUID userId);
}
