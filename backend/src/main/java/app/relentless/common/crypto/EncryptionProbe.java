package app.relentless.common.crypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Checks, for the connection health screen (FR-SET-05), that data keys can still be wrapped and
 * unwrapped: on Cloud Run, that Cloud KMS answers and lets this service use the key. It wraps and
 * unwraps a throwaway key, as the start-up check does.
 */
@Component
public class EncryptionProbe {

    private static final Logger log = LoggerFactory.getLogger(EncryptionProbe.class);

    /** What the check found. */
    public enum Outcome {
        OK,
        /** No key is set, so nothing sensitive can be saved. */
        NOT_CONFIGURED,
        /** The key service didn't answer, refused, or gave back something else. */
        FAILED
    }

    private final EncryptionProperties properties;
    private final ObjectProvider<KeyWrapper> wrapper;

    EncryptionProbe(EncryptionProperties properties, ObjectProvider<KeyWrapper> wrapper) {
        this.properties = properties;
        this.wrapper = wrapper;
    }

    /** Never throws. */
    public Outcome check() {
        if (!StringUtils.hasText(properties.kmsKey()) && !StringUtils.hasText(properties.localSecret())) {
            return Outcome.NOT_CONFIGURED;
        }
        try {
            EncryptionConfig.checkRoundTrip(wrapper.getObject());
            return Outcome.OK;
        } catch (RuntimeException e) {
            // The class only: a KMS error names the key and the project.
            log.warn("Field encryption check failed: {}", e.getClass().getSimpleName());
            return Outcome.FAILED;
        }
    }
}
