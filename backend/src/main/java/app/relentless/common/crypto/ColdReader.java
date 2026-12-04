package app.relentless.common.crypto;

import java.util.UUID;

/**
 * Brings back a sealed value that was moved, still encrypted, to cold storage (D68). In its row
 * the value is replaced by a pointer: format byte {@link #FORMAT}, then where it is. The bytes
 * brought back are the sealed value as it was, so they open as before.
 */
public interface ColdReader {

    /** The format byte of a pointer to a value in cold storage. */
    byte FORMAT = 3;

    /** Whether stored bytes point to cold storage rather than holding the value. */
    static boolean isPointer(byte[] stored) {
        return stored != null && stored.length > 0 && stored[0] == FORMAT;
    }

    /** The sealed value a pointer stands for, from the person's own cold storage. */
    byte[] fetch(UUID userId, byte[] pointer);
}
