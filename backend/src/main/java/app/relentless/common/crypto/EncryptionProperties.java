package app.relentless.common.crypto;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the key that wraps users' data keys comes from ({@code relentless.encryption}).
 *
 * @param kmsKey the Cloud KMS key's full name, from {@code FIELD_ENCRYPTION_KMS_KEY}; empty
 *     outside Cloud Run
 * @param localSecret local development and tests only: a phrase to derive a wrapping key from
 *     when there is no Cloud KMS
 */
@ConfigurationProperties("relentless.encryption")
public record EncryptionProperties(String kmsKey, String localSecret) {

    @Override
    public String toString() {
        return "EncryptionProperties[kmsKey=" + kmsKey + ", localSecret=***]";
    }
}
