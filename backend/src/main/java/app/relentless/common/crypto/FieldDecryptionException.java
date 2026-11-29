package app.relentless.common.crypto;

/**
 * A stored value couldn't be decrypted: it was changed, it belongs to another user or field, or
 * it was never encrypted by {@link FieldCipher}. The message never contains the value.
 */
public class FieldDecryptionException extends RuntimeException {

    public FieldDecryptionException(String message, Throwable cause) {
        super(message, cause);
    }
}
