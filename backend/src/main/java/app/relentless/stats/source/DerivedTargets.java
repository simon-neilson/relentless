package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The user's confirmed derived targets (M3, FR-CTX). Until the context feature provides one, there
 * are none and no target lines are drawn.
 */
public interface DerivedTargets {

    /** The targets in effect on {@code date}. */
    List<Target> activeOn(UUID userId, LocalDate date);
}
