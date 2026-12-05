package app.relentless.logging;

import static app.relentless.logging.EntriesIntegrationTest.DAY;
import static app.relentless.logging.EntriesIntegrationTest.food;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.crypto.SealingBackfill;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Food entries' values are encrypted with the person's own key (SPEC FR-KEY-01, FR-KEY-14). */
class SealedEntriesIntegrationTest extends IntegrationTest {

    @Autowired
    SealingBackfill sealing;

    @Autowired
    RowLevelSecurity rowLevelSecurity;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void aFoodEntrysValuesAreStoredEncryptedAndReadInTheClear() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Flat white", 120, "08:10"));

        Map<String, Object> raw = ownerJdbc()
                .queryForMap("select description, kcal, assumptions from app.food_entry where user_id = ?", user.id());
        for (Object stored : raw.values()) {
            byte[] bytes = (byte[]) stored;
            assertThat(bytes[0]).as("encrypted").isIn((byte) 1, (byte) 2);
            assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain("Flat white", "120");
        }

        JsonNode day = api.body(api.get("/api/v1/days/" + DAY, user.accessToken()));
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("120");
        JsonNode entry = day.get("entries").get(0);
        assertThat(entry.get("description").stringValue()).isEqualTo("Flat white");
        assertThat(entry.get("food").get("kcal").decimalValue()).isEqualByComparingTo("120");
    }

    @Test
    void anActivitysTypeAndValuesAreStoredEncryptedAndCountInTheDay() {
        TestUser user = Consents.consentedUser(api);
        log(
                user,
                Map.of(
                        "kind",
                        "ACTIVITY",
                        "occurredOn",
                        DAY,
                        "description",
                        "Mowing the lawn",
                        "activity",
                        Map.of("type", "mowing", "durationMin", 60, "activeKcal", 310)));

        Map<String, Object> raw = ownerJdbc()
                .queryForMap(
                        "select type, description, duration_min, active_kcal from app.activity_entry where user_id = ?",
                        user.id());
        for (Object stored : raw.values()) {
            byte[] bytes = (byte[]) stored;
            assertThat(bytes[0]).as("encrypted").isIn((byte) 1, (byte) 2);
            assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain("mowing", "Mowing", "310");
        }

        JsonNode day = api.body(api.get("/api/v1/days/" + DAY, user.accessToken()));
        assertThat(day.get("totals").get("activeKcal").decimalValue()).isEqualByComparingTo("310");
        JsonNode activity = day.get("entries").get(0).get("activity");
        assertThat(activity.get("type").stringValue()).isEqualTo("mowing");
        assertThat(activity.get("durationMin").decimalValue()).isEqualByComparingTo("60");
    }

    @Test
    void valuesWaitingToBeEncryptedAreReadAndThenEncrypted() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Banana", 105, null));
        // As the migration leaves an existing row: the value as text, marked not yet encrypted.
        ownerJdbc()
                .update(
                        "update app.food_entry set kcal = decode('00', 'hex') || convert_to('90.0', 'UTF8') where user_id = ?",
                        user.id());
        // A raw heart-rate sample, which plain SQL writes and the time keys.
        ownerJdbc()
                .update(
                        "insert into app.hr_sample (user_id, at, bpm) values (?, now(), decode('00', 'hex') || convert_to('61', 'UTF8'))",
                        user.id());
        // A day of them, packed into one value (D68).
        ownerJdbc()
                .update(
                        "insert into app.hr_sample_day (user_id, date, samples, first_at, last_at)"
                                + " values (?, current_date, decode('00', 'hex') || convert_to('p1|1796342400000:61', 'UTF8'), now(), now())",
                        user.id());
        // The profile's height, kept on the account's own row.
        ownerJdbc()
                .update(
                        "update app.app_user set height_cm = decode('00', 'hex') || convert_to('170.0', 'UTF8') where id = ?",
                        user.id());
        // And the history's state of it, which the app may change only to encrypt.
        ownerJdbc()
                .update(
                        "update app.entity_revision set after = decode('00', 'hex') || convert_to('{\"kcal\":90.0}', 'UTF8')"
                                + " where user_id = ?",
                        user.id());

        JsonNode day = api.body(api.get("/api/v1/days/" + DAY, user.accessToken()));
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("90");

        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            rowLevelSecurity.bindUser(user.id());
            sealing.sealAll(user.id());
        });

        byte[] kcal = ownerJdbc()
                .queryForObject("select kcal from app.food_entry where user_id = ?", byte[].class, user.id());
        assertThat(kcal[0]).isIn((byte) 1, (byte) 2);
        byte[] after = ownerJdbc()
                .queryForObject("select after from app.entity_revision where user_id = ?", byte[].class, user.id());
        assertThat(after[0]).isIn((byte) 1, (byte) 2);
        byte[] bpm =
                ownerJdbc().queryForObject("select bpm from app.hr_sample where user_id = ?", byte[].class, user.id());
        assertThat(bpm[0]).isIn((byte) 1, (byte) 2);
        byte[] packed = ownerJdbc()
                .queryForObject("select samples from app.hr_sample_day where user_id = ?", byte[].class, user.id());
        assertThat(packed[0]).isIn((byte) 1, (byte) 2);
        byte[] height =
                ownerJdbc().queryForObject("select height_cm from app.app_user where id = ?", byte[].class, user.id());
        assertThat(height[0]).isIn((byte) 1, (byte) 2);
        day = api.body(api.get("/api/v1/days/" + DAY, user.accessToken()));
        assertThat(day.get("totals").get("kcal").decimalValue()).isEqualByComparingTo("90");
    }

    @Test
    void aValueMovedToAnotherPersonsRowDoesntOpen() {
        TestUser owner = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        log(owner, food("Toast", 200, null));
        log(other, food("Apple", 80, null));
        ownerJdbc()
                .update(
                        "update app.food_entry set kcal = (select kcal from app.food_entry where user_id = ?)"
                                + " where user_id = ?",
                        owner.id(),
                        other.id());

        assertThat(api.get("/api/v1/days/" + DAY, other.accessToken()))
                .hasFailed()
                .failure()
                .hasMessageContaining("food_entry.kcal can't be decrypted");
    }

    private void log(TestUser user, Map<String, Object> entry) {
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entry))))
                .hasStatus2xxSuccessful();
    }
}
