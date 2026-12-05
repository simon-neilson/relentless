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
    /** An account was linked to an Apple account (FR-IOS-02). */
    AUTH_APPLE_LINKED,
    /** An account was linked to a Microsoft account (D59). */
    AUTH_MICROSOFT_LINKED,
    /** An admin command gave an account a new password, such as the after-deploy check account. */
    AUTH_PASSWORD_CHANGED,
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
    /** Body photos' figures were decrypted and listed (SPEC §4.17, FR-PHOTO-09). */
    BODY_PHOTOS_READ,
    /** A processed body photo was decrypted and returned, to the user or the coach (FR-PHOTO-09). */
    BODY_PHOTO_VIEWED,
    /** A body photo's image was erased for good (FR-PHOTO-07). */
    BODY_PHOTO_ERASED,
    /** Every body photo was erased, when their consent was withdrawn (FR-PHOTO-01). */
    BODY_PHOTOS_ERASED,
    /** Health Connect was disconnected, keeping the data it brought in (FR-DEV-08). */
    HEALTH_CONNECT_DISCONNECTED,
    /** Apple Health was disconnected, keeping the data it brought in (FR-DEV-08, FR-DEV-12). */
    APPLE_HEALTH_DISCONNECTED,
    /** A hub was disconnected and the data it brought in deleted (FR-DEV-08). */
    DEVICE_DATA_DELETED,
    /** A source was connected, or its mapping changed (FR-SRC-02). */
    SOURCE_CONNECTED,
    /** A source was disconnected, keeping what it brought in (FR-SRC-02). */
    SOURCE_DISCONNECTED,
    /** A source was disconnected and what it brought in deleted (FR-SRC-02). */
    SOURCE_DATA_DELETED,
    /** The operator gave an account the admin role (FR-ADM-01). Written by the database command. */
    ADMIN_GRANTED,
    /** The operator took the admin role away (FR-ADM-01). Written by the database command. */
    ADMIN_REVOKED,
    /** The operator let an account's reports be actioned without asking (FR-ADM-19). Database command. */
    FEEDBACK_ACTIONER_GRANTED,
    /** The operator took that away (FR-ADM-19). Written by the database command. */
    FEEDBACK_ACTIONER_REVOKED,
    /** An admin opened a view of the admin console; the view's name, never its figures (FR-ADM-11). */
    ADMIN_VIEWED,
    /** An admin saved, reset, renamed or deleted a demo profile; its id, never what's in it (FR-ADM-14). */
    ADMIN_CHANGED_DEMO,
    /** An admin set or cleared an app's minimum build (FR-ADM-20); the app, never anything else. */
    ADMIN_CHANGED_APP_MINIMUM,
    /** A device's or passkey's copy of the account's key was added (FR-KEY-03). */
    KEY_COPY_ADDED,
    /** A copy of the account's key was removed (FR-KEY-03). */
    KEY_COPY_REMOVED,
    /** A new recovery code was made, voiding the old one (FR-KEY-03). */
    KEY_RECOVERY_CODE_MADE,
    /** The account went to Private custody: Relentless's copy of its key was erased (FR-KEY-02). */
    KEY_CUSTODY_PRIVATE,
    /** The account went back to Standard custody (FR-KEY-02). */
    KEY_CUSTODY_STANDARD,
    /** A person connected their own AI, or changed its provider, key or models; never the key (FR-OWN-06). */
    OWN_AI_CONNECTED,
    /** A person disconnected their own AI, and its key was erased (FR-OWN-06). */
    OWN_AI_DISCONNECTED,
    /** An account became a manager, by a manager invite or the operator's command (FR-SHR-01). */
    MANAGER_GRANTED,
    /** An account stopped being a manager (FR-SHR-09). */
    MANAGER_REVOKED,
    /** A manager made a new code, voiding the old one (FR-SHR-02). */
    MANAGER_CODE_CREATED,
    /** A person started sharing with a manager (FR-SHR-03). */
    SHARE_STARTED,
    /** A person changed what a manager sees (FR-SHR-04). */
    SHARE_CHANGED,
    /** Sharing ended, by the person or the manager (FR-SHR-09). */
    SHARE_ENDED
}
