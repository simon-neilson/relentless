package app.relentless.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The lookups sign-in needs before it knows who the user is. Row-level security hides every other
 * user's rows, so these call narrow {@code security definer} functions (V2 migration) that return
 * only an id or a yes/no.
 */
@Repository
class AuthLookup {

    private final JdbcTemplate jdbc;

    AuthLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<UUID> userIdByEmail(String normalizedEmail) {
        return Optional.ofNullable(
                jdbc.queryForObject("select app.auth_user_id_by_email(?)", UUID.class, normalizedEmail));
    }

    Optional<UUID> userIdByGoogleSubject(String subject) {
        return Optional.ofNullable(
                jdbc.queryForObject("select app.auth_user_id_by_google_subject(?)", UUID.class, subject));
    }

    Optional<UUID> userIdByAppleSubject(String subject) {
        return Optional.ofNullable(
                jdbc.queryForObject("select app.auth_user_id_by_apple_subject(?)", UUID.class, subject));
    }

    Optional<UUID> userIdByMicrosoftSubject(String subject) {
        return Optional.ofNullable(
                jdbc.queryForObject("select app.auth_user_id_by_microsoft_subject(?)", UUID.class, subject));
    }

    Optional<UUID> userIdByRefreshTokenHash(byte[] tokenHash) {
        return Optional.ofNullable(
                jdbc.queryForObject("select app.auth_user_id_by_refresh_token(?)", UUID.class, (Object) tokenHash));
    }

    /** The account an active session belongs to; empty once it has ended. */
    Optional<UUID> sessionUser(UUID sessionId) {
        return Optional.ofNullable(jdbc.queryForObject("select app.auth_session_user(?)", UUID.class, sessionId));
    }

    boolean isSessionActive(UUID sessionId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select app.auth_session_active(?)", Boolean.class, sessionId));
    }
}
