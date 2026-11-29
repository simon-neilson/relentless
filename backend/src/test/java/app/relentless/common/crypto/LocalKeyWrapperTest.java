package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

/** The stand-in for Cloud KMS in local development and tests. */
class LocalKeyWrapperTest {

    private static final byte[] ALICE = "alice".getBytes(StandardCharsets.UTF_8);
    private static final byte[] BOB = "bob".getBytes(StandardCharsets.UTF_8);

    private final LocalKeyWrapper wrapper = new LocalKeyWrapper("a phrase");
    private final byte[] dataKey = randomKey();

    @Test
    void aWrappedKeyUnwrapsToTheSameKey() {
        byte[] wrapped = wrapper.wrap(dataKey, ALICE);

        assertThat(wrapped).isNotEqualTo(dataKey);
        assertThat(wrapper.unwrap(wrapped, ALICE)).isEqualTo(dataKey);
    }

    @Test
    void wrappingTwiceGivesDifferentBytes() {
        assertThat(wrapper.wrap(dataKey, ALICE)).isNotEqualTo(wrapper.wrap(dataKey, ALICE));
    }

    @Test
    void aKeyWrappedForOneContextDoesNotUnwrapForAnother() {
        byte[] wrapped = wrapper.wrap(dataKey, ALICE);

        assertThatThrownBy(() -> wrapper.unwrap(wrapped, BOB)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aChangedWrappedKeyDoesNotUnwrap() {
        byte[] wrapped = wrapper.wrap(dataKey, ALICE);
        wrapped[wrapped.length - 1] ^= 1;

        assertThatThrownBy(() -> wrapper.unwrap(wrapped, ALICE)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> wrapper.unwrap(new byte[5], ALICE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aDifferentPhraseCannotUnwrap() {
        byte[] wrapped = wrapper.wrap(dataKey, ALICE);

        assertThatThrownBy(() -> new LocalKeyWrapper("another phrase").unwrap(wrapped, ALICE))
                .isInstanceOf(IllegalStateException.class);
    }

    private static byte[] randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return key;
    }
}
