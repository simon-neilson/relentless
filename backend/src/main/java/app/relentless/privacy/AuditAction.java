package app.relentless.privacy;

/** The audited events (SPEC §9.3: auth, consent changes, exports, deletions and admin actions). */
public enum AuditAction {
    AUTH_REGISTERED,
    AUTH_LOGGED_IN,
    AUTH_LOGIN_FAILED,
    AUTH_LOGGED_OUT,
    AUTH_REFRESH_TOKEN_REUSED,
    INVITE_CREATED,
    CONSENT_GRANTED,
    CONSENT_WITHDRAWN,
    EXPORT_CREATED,
    ACCOUNT_DELETED
}
