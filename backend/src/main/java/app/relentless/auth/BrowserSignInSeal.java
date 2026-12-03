package app.relentless.auth;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Seals what a browser sign-in carries through the person's browser (D59): the {@code state} sent to
 * the provider, and the ticket handed back to the app or the web. Each is a small JSON value,
 * encrypted and authenticated with AES-256-GCM, so the browser can neither read nor change it, and
 * nothing is kept on the server between the steps.
 *
 * <p>The key is derived from the access-token signing key, so every instance shares it, yet a sealed
 * value can never pass as an access token. The purpose is bound in, so a state can't pass as a
 * ticket.
 */
@Component
final class BrowserSignInSeal {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final byte[] KEY_LABEL = "relentless browser sign-in v1".getBytes(StandardCharsets.UTF_8);

    private final SecretKey key;
    private final JsonMapper json;
    private final SecureRandom random = new SecureRandom();

    BrowserSignInSeal(SecretKey jwtSigningKey, JsonMapper json) {
        this.key = derive(jwtSigningKey);
        this.json = json;
    }

    static SecretKey derive(SecretKey jwtSigningKey) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(jwtSigningKey.getEncoded(), "HmacSHA256"));
            return new SecretKeySpec(mac.doFinal(KEY_LABEL), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't derive the browser sign-in key", e);
        }
    }

    String seal(String purpose, Object value) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(json.writeValueAsBytes(value));
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(ByteBuffer.allocate(iv.length + sealed.length)
                            .put(iv)
                            .put(sealed)
                            .array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Can't seal a browser sign-in value", e);
        }
    }

    /** Empty if the value is malformed, was changed, or was sealed for another purpose. */
    <T> Optional<T> open(String purpose, String sealed, Class<T> type) {
        if (sealed == null || sealed.isBlank() || sealed.length() > 8192) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(sealed);
            if (bytes.length <= IV_BYTES) {
                return Optional.empty();
            }
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES);
            return Optional.of(json.readValue(plain, type));
        } catch (GeneralSecurityException | IllegalArgumentException | JacksonException e) {
            return Optional.empty();
        }
    }
}
