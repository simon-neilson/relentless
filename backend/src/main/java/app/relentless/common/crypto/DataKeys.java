package app.relentless.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Each user's data key: 256 random bits, made on first use and stored only in wrapped form.
 *
 * <p>Nothing is cached, so every call asks the wrapper (Cloud KMS in production) to unwrap the
 * key again. That's one short call per request that reads or writes a sensitive field.
 */
@Component
class DataKeys {

    private static final int KEY_BYTES = 32;

    private final UserDataKeyRepository keys;
    private final ObjectProvider<KeyWrapper> wrapper;
    private final SecureRandom random = new SecureRandom();

    DataKeys(UserDataKeyRepository keys, ObjectProvider<KeyWrapper> wrapper) {
        this.keys = keys;
        this.wrapper = wrapper;
    }

    /**
     * The user's data key, made now if they have none. The caller's transaction is already bound
     * to the user; otherwise row-level security hides and refuses the row.
     */
    SecretKey forUser(UUID userId) {
        KeyWrapper keyWrapper = wrapper.getObject();
        // Bound into the wrapped key, so it only unwraps for this user.
        byte[] context = userId.toString().getBytes(StandardCharsets.UTF_8);

        Optional<UserDataKey> stored = keys.findByUserId(userId);
        if (stored.isEmpty()) {
            byte[] fresh = new byte[KEY_BYTES];
            random.nextBytes(fresh);
            keys.insertIfMissing(UUID.randomUUID(), userId, keyWrapper.wrap(fresh, context), keyWrapper.id());
            // Ours, or the one another request stored a moment earlier.
            stored = keys.findByUserId(userId);
        }
        byte[] wrapped = stored.orElseThrow(() -> new IllegalStateException("No data key could be stored for the user"))
                .getWrappedKey();
        return new SecretKeySpec(keyWrapper.unwrap(wrapped, context), "AES");
    }
}
