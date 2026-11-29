package app.relentless.common.crypto;

/**
 * Wraps (encrypts) and unwraps a user's data key with a key that stays with its keeper: the
 * "key-encryption key" of envelope encryption (SPEC §9.2).
 *
 * <p>The context is bound into the wrapped key without being stored in it. Unwrapping with a
 * different context fails, so one user's wrapped key is useless under another user's id.
 */
interface KeyWrapper {

    byte[] wrap(byte[] dataKey, byte[] context);

    /** @throws RuntimeException if the wrapped key was changed or the context differs */
    byte[] unwrap(byte[] wrappedKey, byte[] context);

    /** Names what does the wrapping. Stored beside each wrapped key. */
    String id();
}
