package app.relentless.common.crypto;

import com.google.cloud.kms.v1.KeyManagementServiceClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.util.StringUtils;

/**
 * Chooses what wraps users' data keys: Cloud KMS on Cloud Run, a local key in development and
 * tests (SPEC §9.2).
 */
@Configuration
class EncryptionConfig {

    private static final Logger log = LoggerFactory.getLogger(EncryptionConfig.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Created on first use, like the Anthropic client, so runs that never touch sensitive fields
     * (such as {@code --mint-invite}) need no key. In production {@link #fieldEncryptionCheck}
     * uses it at start-up.
     */
    @Bean
    @Lazy
    KeyWrapper keyWrapper(EncryptionProperties properties) throws IOException {
        if (StringUtils.hasText(properties.kmsKey())) {
            // Signs in as the service account the app runs as (application default credentials).
            return new KmsKeyWrapper(KeyManagementServiceClient.create(), properties.kmsKey());
        }
        if (StringUtils.hasText(properties.localSecret())) {
            log.warn("Field encryption is wrapping data keys with a local key: for development and tests only");
            return new LocalKeyWrapper(properties.localSecret());
        }
        throw new IllegalStateException("Field encryption has no key. Set FIELD_ENCRYPTION_KMS_KEY to a Cloud KMS key,"
                + " or relentless.encryption.local-secret for local development");
    }

    /**
     * In production, proves before the app takes any traffic that the Cloud KMS key is set, exists
     * and may be used by this service: it wraps and unwraps a throwaway key. If that fails the app
     * doesn't start, so a deploy with a broken key fails and the previous revision keeps serving,
     * rather than the first save of a health note failing later.
     */
    @Bean
    @Profile("prod")
    SmartInitializingSingleton fieldEncryptionCheck(
            EncryptionProperties properties, ObjectProvider<KeyWrapper> wrapper) {
        return () -> {
            if (!StringUtils.hasText(properties.kmsKey())) {
                throw new IllegalStateException("Production needs FIELD_ENCRYPTION_KMS_KEY: the Cloud KMS key's name");
            }
            checkRoundTrip(wrapper.getObject());
            log.info("Field encryption is ready: data keys are wrapped by Cloud KMS");
        };
    }

    static void checkRoundTrip(KeyWrapper wrapper) {
        byte[] probe = new byte[32];
        RANDOM.nextBytes(probe);
        byte[] context = "start-up check".getBytes(StandardCharsets.UTF_8);
        if (!Arrays.equals(probe, wrapper.unwrap(wrapper.wrap(probe, context), context))) {
            throw new IllegalStateException("The key that wraps data keys didn't return what it was given");
        }
    }
}
