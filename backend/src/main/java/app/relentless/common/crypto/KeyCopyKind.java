package app.relentless.common.crypto;

/** What wraps a copy of an account's data key (SPEC §4.23, FR-KEY-03). */
public enum KeyCopyKind {
    /** Cloud KMS, or the local key outside production. Only in Standard custody (FR-KEY-02). */
    KMS,
    /** A secret kept in one signed-in phone's secure storage. */
    DEVICE,
    /** A passkey's PRF output. */
    PASSKEY,
    /** The recovery code. */
    RECOVERY
}
