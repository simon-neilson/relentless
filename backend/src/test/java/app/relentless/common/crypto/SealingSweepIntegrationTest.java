package app.relentless.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The values of someone who doesn't come back are encrypted at start too (FR-KEY-14). */
class SealingSweepIntegrationTest extends IntegrationTest {

    @Autowired
    SealingBackfill sealing;

    @Test
    void theSweepEncryptsEveryStandardAccountsWaitingValues() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        "2026-03-02",
                                        "description",
                                        "A made-up snack",
                                        "food",
                                        Map.of("kcal", 150))))))
                .hasStatus2xxSuccessful();
        // As the migration leaves an existing row, after the person last used the app.
        ownerJdbc()
                .update(
                        "update app.food_entry set kcal = decode('00', 'hex') || convert_to('150.0', 'UTF8') where user_id = ?",
                        user.id());
        ownerJdbc()
                .update(
                        "update app.app_user set height_cm = decode('00', 'hex') || convert_to('171.0', 'UTF8') where id = ?",
                        user.id());

        assertThat(sealing.sweep()).isPositive();

        byte[] kcal = ownerJdbc()
                .queryForObject("select kcal from app.food_entry where user_id = ?", byte[].class, user.id());
        assertThat(kcal[0]).as("encrypted").isIn((byte) 1, (byte) 2);
        byte[] height =
                ownerJdbc().queryForObject("select height_cm from app.app_user where id = ?", byte[].class, user.id());
        assertThat(height[0]).as("encrypted").isIn((byte) 1, (byte) 2);
    }
}
