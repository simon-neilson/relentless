package app.relentless.common.crypto;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Each user's data key: 256 random bits, made on first use and stored only in wrapped form.
 *
 * <p>Unwrapping means a call to Cloud KMS, so an unwrapped key is kept in memory for a few
 * minutes ({@code relentless.encryption.data-key-cache}). The cache saves only that call: every
 * use still reads the user's wrapped key from the database first, so row-level security decides
 * who gets a key, cached or not.
 */
@Component
class DataKeys {

    private static final int KEY_BYTES = 32;
    private static final int MAX_CACHED_KEYS = 1_000;

    private final UserDataKeyRepository keys;
    private final ObjectProvider<KeyWrapper> wrapper;
    private final Cache<UUID, Unwrapped> unwrapped;
    private final SecureRandom random = new SecureRandom();

    DataKeys(UserDataKeyRepository keys, ObjectProvider<KeyWrapper> wrapper, EncryptionProperties properties) {
        this.keys = keys;
        this.wrapper = wrapper;
        this.unwrapped = Caffeine.newBuilder()
                .expireAfterWrite(properties.dataKeyCache())
                .maximumSize(MAX_CACHED_KEYS)
                .build();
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

        Unwrapped cached = unwrapped.getIfPresent(userId);
        if (cached != null && Arrays.equals(cached.wrappedKey(), wrapped)) {
            return cached.key();
        }
        SecretKey key = new SecretKeySpec(keyWrapper.unwrap(wrapped, context), "AES");
        unwrapped.put(userId, new Unwrapped(wrapped, key));
        return key;
    }

    /** An unwrapped key, with the wrapped form it came from so a replaced key is never served. */
    private record Unwrapped(byte[] wrappedKey, SecretKey key) {}
}
