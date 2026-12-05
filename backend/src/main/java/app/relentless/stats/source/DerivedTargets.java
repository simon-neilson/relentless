package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The user's confirmed derived targets (FR-CTX-06), each mapped to a stats metric. The context
 * feature provides them ({@code context.targets.StatsTargets}).
 */
public interface DerivedTargets {

    /** The targets in effect on {@code date}, in the caller's transaction, under the binding it has. */
    List<Target> activeOn(UUID userId, LocalDate date);
}
