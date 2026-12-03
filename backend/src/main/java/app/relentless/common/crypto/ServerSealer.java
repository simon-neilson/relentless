package app.relentless.common.crypto;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Seals a credential the server keeps for an account but isn't health data, such as Apple's refresh
 * token (FR-IOS-02), with the server's own key: Cloud KMS in production ({@link KeyWrapper}).
 *
 * <p>Unlike {@link FieldCipher}, it doesn't use the person's data key, so it works whether or not
 * their key is unlocked (FR-KEY-01): deleting an account must be able to revoke the credential.
 * Each value is bound to its account and its purpose, so moved to another row or column it no
 * longer opens.
 */
@Service
public class ServerSealer {

    private final ObjectProvider<KeyWrapper> wrapper;

    ServerSealer(ObjectProvider<KeyWrapper> wrapper) {
        this.wrapper = wrapper;
    }

    /** @param purpose where the value is kept, for example {@code app_user.apple_refresh_token} */
    public byte[] seal(UUID userId, String purpose, String plaintext) {
        return wrapper.getObject().wrap(plaintext.getBytes(StandardCharsets.UTF_8), context(userId, purpose));
    }

    /** @throws RuntimeException if the value was changed, or belongs to another account or purpose */
    public String open(UUID userId, String purpose, byte[] sealed) {
        return new String(wrapper.getObject().unwrap(sealed, context(userId, purpose)), StandardCharsets.UTF_8);
    }

    private static byte[] context(UUID userId, String purpose) {
        return ("server-sealed:" + purpose + ":" + userId).getBytes(StandardCharsets.UTF_8);
    }
}
