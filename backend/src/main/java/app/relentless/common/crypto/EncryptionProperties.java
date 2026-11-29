package app.relentless.common.crypto;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the key that wraps users' data keys comes from ({@code relentless.encryption}).
 *
 * @param kmsKey the Cloud KMS key's full name, from {@code FIELD_ENCRYPTION_KMS_KEY}; empty
 *     outside Cloud Run
 * @param localSecret local development and tests only: a phrase to derive a wrapping key from
 *     when there is no Cloud KMS
 * @param dataKeyCache how long an unwrapped data key is kept in memory, to save asking Cloud KMS
 *     again on every request; zero turns the cache off
 */
@Validated
@ConfigurationProperties("relentless.encryption")
public record EncryptionProperties(
        String kmsKey, String localSecret, @NotNull Duration dataKeyCache) {

    @Override
    public String toString() {
        return "EncryptionProperties[kmsKey=" + kmsKey + ", localSecret=***, dataKeyCache=" + dataKeyCache + "]";
    }
}
