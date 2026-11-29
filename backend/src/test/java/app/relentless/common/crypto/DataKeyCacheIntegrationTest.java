package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionTemplate;

/** Unwrapped data keys are kept for a few minutes, so a run of requests unwraps (calls KMS) once. */
@Import(DataKeyCacheIntegrationTest.CountingWrapperConfig.class)
class DataKeyCacheIntegrationTest extends IntegrationTest {

    private static final String FIELD = "context_section.body_md";

    @Autowired
    private FieldCipher cipher;

    @Autowired
    private CountingKeyWrapper wrapper;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @BeforeEach
    void startCounting() {
        wrapper.unwraps.set(0);
    }

    @Test
    void aRunOfUsesUnwrapsTheKeyOnce() {
        TestUser user = api.registerUser();

        String stored = as(user, () -> cipher.encrypt(user.id(), FIELD, "first"));
        as(user, () -> cipher.encrypt(user.id(), FIELD, "second"));
        String read = as(user, () -> cipher.decrypt(user.id(), FIELD, stored));

        assertThat(read).isEqualTo("first");
        assertThat(wrapper.unwraps).hasValue(1);
    }

    @Test
    void eachUserHasTheirOwnKey() {
        TestUser alice = api.registerUser();
        TestUser bob = api.registerUser();

        String alices = as(alice, () -> cipher.encrypt(alice.id(), FIELD, "alice's note"));
        as(bob, () -> cipher.encrypt(bob.id(), FIELD, "bob's note"));

        assertThat(wrapper.unwraps).hasValue(2);
        assertThatThrownBy(() -> as(bob, () -> cipher.decrypt(bob.id(), FIELD, alices)))
                .isInstanceOf(FieldDecryptionException.class);
    }

    @Test
    void aCachedKeyStillNeedsATransactionBoundToItsUser() {
        TestUser alice = api.registerUser();
        TestUser bob = api.registerUser();
        as(alice, () -> cipher.encrypt(alice.id(), FIELD, "alice's note"));

        // Alice's key is in the cache now, but only her own transaction can see her key row.
        assertThatThrownBy(() -> as(bob, () -> cipher.encrypt(alice.id(), FIELD, "written as bob")))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> cipher.encrypt(alice.id(), FIELD, "written as nobody"))
                .isInstanceOf(RuntimeException.class);
    }

    private <T> T as(TestUser user, Supplier<T> work) {
        return transaction.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return work.get();
        });
    }

    @TestConfiguration
    static class CountingWrapperConfig {

        @Bean
        @Primary
        CountingKeyWrapper countingKeyWrapper() {
            return new CountingKeyWrapper(new LocalKeyWrapper("tests-only"));
        }
    }

    /** The local wrapper, counting how often it's asked to unwrap: each one is a KMS call in production. */
    static final class CountingKeyWrapper implements KeyWrapper {

        final AtomicInteger unwraps = new AtomicInteger();
        private final KeyWrapper delegate;

        CountingKeyWrapper(KeyWrapper delegate) {
            this.delegate = delegate;
        }

        @Override
        public byte[] wrap(byte[] dataKey, byte[] context) {
            return delegate.wrap(dataKey, context);
        }

        @Override
        public byte[] unwrap(byte[] wrappedKey, byte[] context) {
            unwraps.incrementAndGet();
            return delegate.unwrap(wrappedKey, context);
        }

        @Override
        public String id() {
            return delegate.id();
        }
    }
}
