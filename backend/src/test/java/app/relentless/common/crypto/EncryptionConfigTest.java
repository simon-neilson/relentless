package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Which key wraps data keys, and the production start-up check. */
class EncryptionConfigTest {

    private static final String KMS_KEY = "projects/p/locations/l/keyRings/r/cryptoKeys/k";

    private static final Duration CACHE = Duration.ofMinutes(5);

    private final EncryptionConfig config = new EncryptionConfig();

    @Test
    void aLocalSecretGivesTheLocalWrapper() throws Exception {
        KeyWrapper wrapper = config.keyWrapper(new EncryptionProperties("", "a phrase", CACHE));

        assertThat(wrapper).isInstanceOf(LocalKeyWrapper.class);
        assertThat(wrapper.id()).isEqualTo("local");
    }

    @Test
    void withNoKeyAtAllTheWrapperSaysWhatToSet() {
        assertThatThrownBy(() -> config.keyWrapper(new EncryptionProperties("", "", CACHE)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FIELD_ENCRYPTION_KMS_KEY");
        assertThatThrownBy(() -> config.keyWrapper(new EncryptionProperties(null, null, CACHE)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void productionRefusesToStartWithoutAKmsKey() {
        var check = config.fieldEncryptionCheck(
                new EncryptionProperties("", "a phrase", CACHE), providing(new LocalKeyWrapper("a phrase")));

        assertThatThrownBy(check::afterSingletonsInstantiated)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FIELD_ENCRYPTION_KMS_KEY");
    }

    @Test
    void productionStartsWhenTheKeyWrapsAndUnwraps() {
        var check = config.fieldEncryptionCheck(
                new EncryptionProperties(KMS_KEY, "", CACHE), providing(new LocalKeyWrapper("stands in for KMS")));

        assertThatCode(check::afterSingletonsInstantiated).doesNotThrowAnyException();
    }

    @Test
    void productionRefusesToStartWhenTheKeyCannotBeUsed() {
        KeyWrapper denied = new KeyWrapper() {
            @Override
            public byte[] wrap(byte[] dataKey, byte[] context) {
                throw new IllegalStateException("PERMISSION_DENIED");
            }

            @Override
            public byte[] unwrap(byte[] wrappedKey, byte[] context) {
                throw new IllegalStateException("PERMISSION_DENIED");
            }

            @Override
            public String id() {
                return KMS_KEY;
            }
        };
        var check = config.fieldEncryptionCheck(new EncryptionProperties(KMS_KEY, "", CACHE), providing(denied));

        assertThatThrownBy(check::afterSingletonsInstantiated).hasMessageContaining("PERMISSION_DENIED");
    }

    @Test
    void propertiesNeverPrintTheLocalSecret() {
        assertThat(new EncryptionProperties(KMS_KEY, "a phrase", CACHE).toString())
                .contains(KMS_KEY)
                .doesNotContain("a phrase");
    }

    private static ObjectProvider<KeyWrapper> providing(KeyWrapper wrapper) {
        return new ObjectProvider<>() {
            @Override
            public KeyWrapper getObject() {
                return wrapper;
            }
        };
    }
}
