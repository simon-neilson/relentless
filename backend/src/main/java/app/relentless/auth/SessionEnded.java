package app.relentless.auth;

import java.util.UUID;

/**
 * A session was signed out or revoked, inside the transaction that ended it, which is bound to the
 * user. Your key listens, to remove the device's copy of the key (SPEC FR-KEY-03).
 */
public record SessionEnded(UUID userId, UUID sessionId) {}
