package app.relentless.keys;

import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Before the operator offers Private to everyone (FR-KEY-14), admins can choose it, so it can be
 * tried on real phones. Made-up accounts.
 */
class PrivateOfferedIntegrationTest extends IntegrationTest {

    private static final String KEY = "/api/v1/me/key";

    @Test
    void privateIsOfferedToAdminsOnlyUntilTheSwitchIsOn() {
        TestUser someone = consentedUser(api);
        TestUser admin = consentedUser(api);
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
        try {
            assertThat(api.body(api.get(KEY, someone.accessToken()))
                            .get("privateOffered")
                            .booleanValue())
                    .isFalse();
            assertThat(api.post(KEY + "/private", someone.accessToken(), null)).hasStatus(HttpStatus.NOT_FOUND);

            assertThat(api.body(api.get(KEY, admin.accessToken()))
                            .get("privateOffered")
                            .booleanValue())
                    .isTrue();
        } finally {
            ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, admin.email());
        }
    }
}
