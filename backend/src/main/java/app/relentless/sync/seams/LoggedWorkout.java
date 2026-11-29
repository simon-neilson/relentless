package app.relentless.sync.seams;

import java.time.Instant;
import java.util.UUID;

/** A workout logged in the app, with when it ran. */
public record LoggedWorkout(UUID id, Instant startedAt, Instant endedAt) {}
