package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** Field-level encryption for the sensitive health class (SPEC §9.2, §9.3). */
class FieldCipherIntegrationTest extends IntegrationTest {

    private static final String FIELD = "context_section.body_md";
    private static final String NOTE = "Asthma since childhood. Salbutamol before hard sessions.";

    @Autowired
    private FieldCipher cipher;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Test
    void aValueIsStoredUnreadableAndComesBackAsItWas() {
        TestUser user = api.registerUser();

        String stored = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));

        assertThat(stored).startsWith("v1.").doesNotContain("Asthma").doesNotContain("Salbutamol");
        assertThat(as(user, () -> cipher.decrypt(user.id(), FIELD, stored))).isEqualTo(NOTE);
    }

    @Test
    void aLongValueIsCompressedBeforeItIsEncrypted() {
        TestUser user = api.registerUser();
        String longNote = (NOTE + "\n").repeat(100);

        String text = as(user, () -> cipher.encrypt(user.id(), FIELD, longNote));
        byte[] binary = as(user, () -> cipher.encryptText(user.id(), FIELD, longNote));

        assertThat(text).startsWith("v2.");
        assertThat(text.length()).isLessThan(longNote.length() / 3);
        assertThat(binary[0]).isEqualTo((byte) 2);
        assertThat(binary.length).isLessThan(longNote.length() / 4);
        assertThat(as(user, () -> cipher.decrypt(user.id(), FIELD, text))).isEqualTo(longNote);
        assertThat(as(user, () -> cipher.decryptText(user.id(), FIELD, binary))).isEqualTo(longNote);
    }

    /** V202612051600 moves coach outputs from v1 text to bytes this way, without decrypting them. */
    @Test
    void aV1TextValueMovedToBytesInSqlStillOpens() {
        TestUser user = api.registerUser();
        String text = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));

        byte[] moved = ownerJdbc()
                .queryForObject("select '\\x01'::bytea || decode(substr(?, 4), 'base64')", byte[].class, text);

        assertThat(as(user, () -> cipher.decryptText(user.id(), FIELD, moved))).isEqualTo(NOTE);
    }

    @Test
    void aShortValueIsEncryptedAsBefore() {
        TestUser user = api.registerUser();

        byte[] binary = as(user, () -> cipher.encryptText(user.id(), FIELD, NOTE));

        assertThat(binary[0]).isEqualTo((byte) 1);
        assertThat(as(user, () -> cipher.decryptBytes(user.id(), FIELD, binary)))
                .isEqualTo(NOTE.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void theSameTextEncryptsDifferentlyEachTime() {
        TestUser user = api.registerUser();

        String first = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));
        String second = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void emptyTextAndLongTextRoundTrip() {
        TestUser user = api.registerUser();
        String longNote = (NOTE + "\n").repeat(500) + "Ünïcödé ✓";

        for (String text : new String[] {"", longNote}) {
            String stored = as(user, () -> cipher.encrypt(user.id(), FIELD, text));
            assertThat(as(user, () -> cipher.decrypt(user.id(), FIELD, stored))).isEqualTo(text);
        }
    }

    @Test
    void aUserHasOneDataKeyAndOnlyItsWrappedFormIsStored() {
        TestUser user = api.registerUser();
        assertThat(dataKeyRows(user.id())).isZero();

        as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));
        as(user, () -> cipher.encrypt(user.id(), FIELD, "something else"));

        assertThat(dataKeyRows(user.id())).isEqualTo(1);
        Map<String, Object> row = ownerJdbc()
                .queryForMap("select wrapped_key, wrapped_by from app.data_key_copy where user_id = ?", user.id());
        assertThat(row.get("wrapped_by")).isEqualTo("local");
        // A nonce and an authentication tag around the 32-byte key: not the bare key.
        assertThat((byte[]) row.get("wrapped_key")).hasSize(12 + 32 + 16);
    }

    @Test
    void anotherUserCannotDecryptIt() {
        TestUser alice = api.registerUser();
        TestUser bob = api.registerUser();
        String stored = as(alice, () -> cipher.encrypt(alice.id(), FIELD, NOTE));

        assertThatThrownBy(() -> as(bob, () -> cipher.decrypt(bob.id(), FIELD, stored)))
                .isInstanceOf(FieldDecryptionException.class)
                .hasMessageNotContaining("Asthma");
    }

    @Test
    void aValueMovedToAnotherFieldDoesNotDecrypt() {
        TestUser user = api.registerUser();
        String stored = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));

        assertThatThrownBy(() -> as(user, () -> cipher.decrypt(user.id(), "measurement.note", stored)))
                .isInstanceOf(FieldDecryptionException.class);
    }

    @Test
    void aChangedValueDoesNotDecrypt() {
        TestUser user = api.registerUser();
        String stored = as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));
        char last = stored.charAt(stored.length() - 2);
        String changed = stored.substring(0, stored.length() - 2)
                + (last == 'A' ? 'B' : 'A')
                + stored.charAt(stored.length() - 1);

        assertThatThrownBy(() -> as(user, () -> cipher.decrypt(user.id(), FIELD, changed)))
                .isInstanceOf(FieldDecryptionException.class);
        assertThatThrownBy(() -> as(user, () -> cipher.decrypt(user.id(), FIELD, "v1.not base64!")))
                .isInstanceOf(FieldDecryptionException.class);
        assertThatThrownBy(() -> as(user, () -> cipher.decrypt(user.id(), FIELD, "v1.AAAA")))
                .isInstanceOf(FieldDecryptionException.class);
    }

    @Test
    void textThatWasNeverEncryptedIsRefusedNotReturned() {
        TestUser user = api.registerUser();

        assertThatThrownBy(() -> as(user, () -> cipher.decrypt(user.id(), FIELD, NOTE)))
                .isInstanceOf(FieldDecryptionException.class)
                .hasMessageNotContaining("Asthma");
    }

    @Test
    void outsideATransactionBoundToTheUserNothingIsEncrypted() {
        TestUser user = api.registerUser();
        TestUser other = api.registerUser();

        assertThatThrownBy(() -> cipher.encrypt(user.id(), FIELD, NOTE)).isInstanceOf(RuntimeException.class);
        // Bound to someone else: row-level security refuses to store a key for this user.
        assertThatThrownBy(() -> as(other, () -> cipher.encrypt(user.id(), FIELD, NOTE)))
                .isInstanceOf(RuntimeException.class);
        assertThat(dataKeyRows(user.id())).isZero();
    }

    @Test
    void deletingTheAccountDeletesItsDataKey() {
        TestUser user = api.registerUser();
        as(user, () -> cipher.encrypt(user.id(), FIELD, NOTE));
        assertThat(dataKeyRows(user.id())).isEqualTo(1);

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", TestApi.googleToken(user))))
                .hasStatus2xxSuccessful();

        assertThat(dataKeyRows(user.id())).isZero();
    }

    /** Runs the work as a service method would: in a transaction bound to the user. */
    private <T> T as(TestUser user, Supplier<T> work) {
        return transaction.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return work.get();
        });
    }

    private static int dataKeyRows(UUID userId) {
        return ownerJdbc()
                .queryForObject("select count(*) from app.data_key_copy where user_id = ?", Integer.class, userId);
    }
}
