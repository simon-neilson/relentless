package app.relentless.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * A phone or browser signed in to the account (FR-WEB-04).
 *
 * @param id the session, to sign it out with
 * @param kind the phone app or a web browser
 * @param label what it is, such as "Chrome on macOS" or "Phone app"
 * @param signedInAt when it signed in
 * @param lastUsedAt when it last renewed its sign-in, which it does every few minutes while in use
 * @param current whether it's the one asking
 */
public record SignedInDevice(
        UUID id, Kind kind, String label, Instant signedInAt, Instant lastUsedAt, boolean current) {

    @Schema(name = "SignedInDeviceKind")
    public enum Kind {
        APP,
        WEB
    }
}
