package app.relentless.privacy;

/** Who caused an audited event. */
public enum AuditActor {
    /** The signed-in user. */
    USER,
    /** The app itself, for example when it revokes a session after token reuse. */
    SYSTEM,
    /** The owner, through an admin command such as minting an invite. */
    ADMIN
}
