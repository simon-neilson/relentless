package app.relentless.common.cold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Old sealed values move, still sealed, to cold storage and read back as before; packs nothing
 * points to are removed some weeks later (D68).
 */
class ColdTierIntegrationTest extends IntegrationTest {

    private static final String DAY = LocalDate.now().toString();

    @Autowired
    ColdMover mover;

    @Autowired
    ColdStore store;

    @Autowired
    ColdValues cold;

    @Test
    void anOldRevisionMovesAndStillUndoes() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = log(user, food("Porridge with oats, banana and a spoon of peanut butter", 420));
        age("entity_revision", user.id(), "400 days");

        assertThat(mover.run(user.id())).isEqualTo(1);

        assertThat(firstBytes("after", user.id())).containsExactly(3);
        assertThat(store.list("v1/" + user.id() + "/")).hasSize(1);
        // Undo reads the moved state back.
        assertThat(api.post(
                        "/api/v1/changesets/" + logged.get("changesetId").stringValue() + "/undo",
                        user.accessToken(),
                        null))
                .hasStatusOk();
        assertThat(entries(user)).isEmpty();
        // Nothing more is due.
        assertThat(mover.run(user.id())).isZero();
    }

    @Test
    void recentValuesStay() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Porridge with oats, banana and a spoon of peanut butter", 420));
        age("entity_revision", user.id(), "300 days");

        assertThat(mover.run(user.id())).isZero();
        assertThat(firstBytes("after", user.id())).doesNotContain(3);
    }

    @Test
    void aPackNothingPointsToGoesWeeksLater() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Porridge with oats, banana and a spoon of peanut butter", 420));
        age("entity_revision", user.id(), "400 days");
        mover.run(user.id());
        // Its pointers go (as a later sweep would delete the rows), and the pack is a few days old.
        ownerJdbc().update("delete from app.entity_revision where user_id = ?", user.id());
        ownerJdbc()
                .update("update app.cold_pack set created_at = now() - interval '2 days' where user_id = ?", user.id());

        mover.clearUp(user.id());
        assertThat(unreferenced(user.id())).isTrue();
        assertThat(store.list("v1/" + user.id() + "/")).hasSize(1);

        ownerJdbc()
                .update(
                        "update app.cold_pack set unreferenced_at = now() - interval '36 days' where user_id = ?",
                        user.id());
        mover.clearUp(user.id());
        assertThat(store.list("v1/" + user.id() + "/")).isEmpty();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.cold_pack where user_id = ?", Integer.class, user.id()))
                .isZero();
    }

    @Test
    void aDeletedAccountsColdStorageIsRemoved() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Porridge with oats, banana and a spoon of peanut butter", 420));
        age("entity_revision", user.id(), "400 days");
        mover.run(user.id());

        cold.forgetAfterCommit(user.id());

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> assertThat(store.list("v1/" + user.id() + "/")).isEmpty());
    }

    private void age(String table, UUID user, String age) {
        ownerJdbc()
                .update("update app." + table + " set updated_at = now() - ?::interval where user_id = ?", age, user);
    }

    private static List<Integer> firstBytes(String column, UUID user) {
        return ownerJdbc()
                .queryForList(
                        "select get_byte(" + column + ", 0) from app.entity_revision where user_id = ? and " + column
                                + " is not null",
                        Integer.class,
                        user);
    }

    private static boolean unreferenced(UUID user) {
        return Boolean.TRUE.equals(ownerJdbc()
                .queryForObject(
                        "select bool_and(unreferenced_at is not null) from app.cold_pack where user_id = ?",
                        Boolean.class,
                        user));
    }

    private static Map<String, Object> food(String description, int kcal) {
        return Map.of("kind", "FOOD", "occurredOn", DAY, "description", description, "food", Map.of("kcal", kcal));
    }

    private JsonNode log(TestUser user, Map<String, Object> entry) {
        var result = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entry)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    private JsonNode entries(TestUser user) {
        return api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken()))
                .get("entries");
    }
}
