package app.relentless.privacy;

/**
 * The audited events (SPEC §9.3: auth, consent changes, exports, deletions and admin actions), plus
 * changes to context and reads of the sensitive health class (§9.2).
 */
public enum AuditAction {
    AUTH_REGISTERED,
    AUTH_LOGGED_IN,
    AUTH_LOGIN_FAILED,
    AUTH_LOGGED_OUT,
    AUTH_REFRESH_TOKEN_REUSED,
    /** An account was linked to a Google account, which from then on is its only sign-in. */
    AUTH_GOOGLE_LINKED,
    INVITE_CREATED,
    CONSENT_GRANTED,
    CONSENT_WITHDRAWN,
    EXPORT_CREATED,
    /** A profile data set was loaded into the account (temporary testing tool, app.relentless.dataset). */
    DATASET_IMPORTED,
    ACCOUNT_DELETED,
    CONTEXT_SECTION_CREATED,
    CONTEXT_SECTION_UPDATED,
    CONTEXT_SECTION_RESTORED,
    CONTEXT_SECTION_DELETED,
    /** A section of the sensitive health class was decrypted and returned (SPEC §9.2). */
    SENSITIVE_CONTEXT_READ,
    /** Measurements of a sensitive type, such as blood pressure, were decrypted and returned (SPEC §9.2). */
    SENSITIVE_MEASUREMENT_READ,
    /** Health Connect was disconnected, keeping the data it brought in (FR-DEV-08). */
    HEALTH_CONNECT_DISCONNECTED,
    /** Health Connect was disconnected and the data it brought in deleted (FR-DEV-08). */
    DEVICE_DATA_DELETED
}
