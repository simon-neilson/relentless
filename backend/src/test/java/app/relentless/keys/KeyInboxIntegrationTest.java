package app.relentless.keys;

import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.crypto.KeyInbox;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The inbox (SPEC FR-KEY-07): what arrives with no one there is folded in at once for a Standard
 * account, and waits sealed for a Private one until a request brings the key. Made-up records.
 */
@TestPropertySource(properties = "relentless.privacy.user-keys.private-offered=true")
class KeyInboxIntegrationTest extends IntegrationTest {

    private static final String KEY = "/api/v1/me/key";
    private static final String KIND = "test.reading";
    private static final String RECORD = "{\"made-up\":\"a reading of 4321\"}";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** What the test kind's handler folded in, by account. */
    static final List<Map.Entry<UUID, String>> FOLDED = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class TestKind {

        @Bean
        KeyInbox.Handler testReadings() {
            return new KeyInbox.Handler() {
                @Override
                public String kind() {
                    return KIND;
                }

                @Override
                public void fold(UUID userId, String record) {
                    FOLDED.add(Map.entry(userId, record));
                }
            };
        }
    }

    @Autowired
    KeyInbox inbox;

    @Autowired
    RowLevelSecurity rowLevelSecurity;

    @Autowired
    PlatformTransactionManager transactionManager;

    @BeforeEach
    void clear() {
        FOLDED.clear();
    }

    @Test
    void aStandardAccountsRecordIsFoldedInAtOnce() {
        TestUser user = consentedUser(api);

        deliver(user, RECORD);

        assertThat(FOLDED).containsExactly(Map.entry(user.id(), RECORD));
        assertThat(waiting(user)).isZero();
    }

    @Test
    void aPrivateAccountsRecordWaitsSealedUntilARequestBringsTheKey() {
        TestUser user = consentedUser(api);
        byte[] device = new byte[32];
        RANDOM.nextBytes(device);
        String key = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        assertThat(api.post(KEY + "/private", user.accessToken(), null)).hasStatusOk();

        Map<String, Object> keys =
                ownerJdbc().queryForMap("select public_key, private_key from app.app_user where id = ?", user.id());
        assertThat((byte[]) keys.get("public_key")).hasSize(32);
        assertThat((byte[]) keys.get("private_key")).isNotNull();

        deliver(user, RECORD);

        assertThat(FOLDED).isEmpty();
        assertThat(waiting(user)).isEqualTo(1);
        byte[] sealed = ownerJdbc()
                .queryForObject("select sealed from app.key_inbox where user_id = ?", byte[].class, user.id());
        assertThat(new String(sealed, StandardCharsets.ISO_8859_1)).doesNotContain("4321", "made-up");

        // A request without the key leaves it waiting.
        assertThat(get(user, null)).hasStatusOk();
        assertThat(waiting(user)).isEqualTo(1);
        assertThat(FOLDED).isEmpty();

        // One that brings it folds it in first.
        assertThat(get(user, key)).hasStatusOk();
        assertThat(FOLDED).containsExactly(Map.entry(user.id(), RECORD));
        assertThat(waiting(user)).isZero();
    }

    @Test
    void goingBackToStandardFoldsInWhatWaits() {
        TestUser user = consentedUser(api);
        byte[] device = new byte[32];
        RANDOM.nextBytes(device);
        String key = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        api.post(KEY + "/private", user.accessToken(), null);
        deliver(user, RECORD);
        assertThat(waiting(user)).isEqualTo(1);

        var request = mvc.post()
                .uri(KEY + "/standard")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .header("X-Relentless-Key", key);
        assertThat(request.exchange()).hasStatusOk();

        assertThat(FOLDED).containsExactly(Map.entry(user.id(), RECORD));
        assertThat(waiting(user)).isZero();
    }

    private void deliver(TestUser user, String record) {
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            rowLevelSecurity.bindUser(user.id());
            inbox.deliver(user.id(), KIND, record);
        });
    }

    private int waiting(TestUser user) {
        return ownerJdbc()
                .queryForObject("select count(*) from app.key_inbox where user_id = ?", Integer.class, user.id());
    }

    private MvcTestResult get(TestUser user, String key) {
        var request = mvc.get().uri(KEY).header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
        if (key != null) {
            request.header("X-Relentless-Key", key);
        }
        return request.exchange();
    }

    /** Adds a device copy and returns its header value. */
    private String addDeviceCopy(TestUser user, byte[] secret) {
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        MvcTestResult added = api.post(
                KEY + "/copies",
                user.accessToken(),
                Map.of("kind", "DEVICE", "label", "Test phone", "secret", encoded));
        assertThat(added).hasStatus(HttpStatus.CREATED);
        return api.body(added).get("id").stringValue() + "." + encoded;
    }
}
