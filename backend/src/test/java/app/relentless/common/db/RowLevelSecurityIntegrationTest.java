package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The database's second layer of isolation (SPEC §9.3): even a query with no user filter at all,
 * run as the app role, sees and changes only the rows of the user bound to the transaction.
 */
class RowLevelSecurityIntegrationTest extends IntegrationTest {

    private static final List<String> USER_OWNED_TABLES = List.of(
            "refresh_token",
            "consent",
            "setting",
            "audit_event",
            "context_section",
            "data_key_copy",
            "coverage_template",
            "coverage_state",
            "external_ref",
            "sleep_session",
            "hr_daily",
            "hr_sample_day",
            "health_sync_state",
            "steps_by_hour",
            "device_day_hub",
            // Marked by the steps the sync brought in.
            "day_summary");

    /** Connects as the app role, like the app itself. */
    @Autowired
    private JdbcTemplate appJdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private FieldCipher fieldCipher;

    private TestUser alice;
    private TestUser bob;

    @BeforeEach
    void twoUsersWithData() {
        alice = userWithData();
        bob = userWithData();
    }

    @Test
    void aBoundTransactionSeesOnlyThatUsersRows() {
        transaction.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(alice.id());

            assertThat(appJdbc.queryForList("select id from app_user", UUID.class))
                    .containsExactly(alice.id());
            for (String table : USER_OWNED_TABLES) {
                assertThat(appJdbc.queryForList("select distinct user_id from " + table, UUID.class))
                        .as(table)
                        .containsExactly(alice.id());
            }
        });
    }

    @Test
    void theOwnerSeesEveryonesRowsButTheAppRoleDoesNot() {
        for (String table : USER_OWNED_TABLES) {
            assertThat(ownerJdbc()
                            .queryForObject(
                                    "select count(distinct user_id) from app." + table + " where user_id in (?, ?)",
                                    Integer.class,
                                    alice.id(),
                                    bob.id()))
                    .as(table)
                    .isEqualTo(2);
        }
    }

    @Test
    void anUnboundTransactionSeesNoUserRows() {
        transaction.executeWithoutResult(status -> {
            assertThat(appJdbc.queryForObject("select count(*) from app_user", Integer.class))
                    .isZero();
            for (String table : USER_OWNED_TABLES) {
                assertThat(appJdbc.queryForObject("select count(*) from " + table, Integer.class))
                        .as(table)
                        .isZero();
            }
        });
    }

    @Test
    void theBindingEndsWithTheTransaction() {
        transaction.executeWithoutResult(status -> rowLevelSecurity.bindUser(alice.id()));

        transaction.executeWithoutResult(
                status -> assertThat(appJdbc.queryForObject("select count(*) from app_user", Integer.class))
                        .isZero());
    }

    @Test
    void aBoundTransactionCannotChangeAnotherUsersRows() {
        transaction.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(alice.id());

            assertThat(appJdbc.update("update app_user set preferred_name = 'Mallory' where id = ?", bob.id()))
                    .isZero();
            assertThat(appJdbc.update("update setting set value = '0' where user_id = ?", bob.id()))
                    .isZero();
            assertThat(appJdbc.update("delete from setting where user_id = ?", bob.id()))
                    .isZero();
            assertThat(appJdbc.update("delete from app_user where id = ?", bob.id()))
                    .isZero();
        });

        assertThat(ownerJdbc()
                        .queryForObject("select count(*) from app.setting where user_id = ?", Integer.class, bob.id()))
                .isEqualTo(1);
        assertThat(ownerJdbc()
                        .queryForObject("select preferred_name from app.app_user where id = ?", String.class, bob.id()))
                .isNull();
    }

    @Test
    void aBoundTransactionCannotInsertRowsForAnotherUser() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
                    rowLevelSecurity.bindUser(alice.id());
                    appJdbc.update(
                            "insert into setting (id, user_id, key, value) values (?, ?, 'sync.hrRawRetentionDays', '5')",
                            UUID.randomUUID(),
                            bob.id());
                }))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("violates row-level security policy");
    }

    @Test
    void theAuditTrailIsAppendOnlyForTheAppRole() {
        transaction.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(alice.id());
            assertThatThrownBy(
                            () -> appJdbc.update("update audit_event set action = 'X' where user_id = ?", alice.id()))
                    .rootCause()
                    .hasMessageContaining("permission denied");
            status.setRollbackOnly();
        });
        transaction.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(alice.id());
            assertThatThrownBy(() -> appJdbc.update("delete from audit_event where user_id = ?", alice.id()))
                    .rootCause()
                    .hasMessageContaining("permission denied");
            status.setRollbackOnly();
        });
    }

    @Test
    void theAppRoleIsNotPrivileged() {
        Map<String, Object> role =
                appJdbc.queryForMap("select rolsuper, rolbypassrls from pg_roles where rolname = current_user");

        assertThat(role).containsEntry("rolsuper", false).containsEntry("rolbypassrls", false);
    }

    @Test
    void bindingNeedsATransaction() {
        assertThatThrownBy(() -> rowLevelSecurity.bindUser(alice.id())).isInstanceOf(IllegalStateException.class);
    }

    /**
     * A user with rows in every user-owned table: tokens, consents, a setting, audit events, context,
     * coverage and device data.
     */
    private TestUser userWithData() {
        TestUser user = api.registerUser();
        api.post(
                "/api/v1/me/consents",
                user.accessToken(),
                Map.of(
                        "decisions",
                        List.of(
                                Map.of("kind", "TERMS", "action", "GRANT", "version", 1),
                                Map.of("kind", "HEALTH_DATA", "action", "GRANT", "version", 1))));
        api.patch("/api/v1/settings", user.accessToken(), Map.of("undo.seconds", 20));
        String sectionId = api.body(api.get("/api/v1/context/sections", user.accessToken()))
                .get("sections")
                .get(0)
                .get("id")
                .stringValue();
        // A checklist item of the user's own, and a status on a default one.
        String items = "/api/v1/context/coverage/" + sectionId + "/items";
        assertThat(api.post(items, user.accessToken(), Map.of("label", "Shift pattern", "importance", "USEFUL")))
                .hasStatus(HttpStatus.CREATED);
        assertThat(api.put(items + "/age_sex_height", user.accessToken(), Map.of("status", "COVERED")))
                .hasStatusOk();
        // Device data: a sleep session (and its external_ref), a day of heart rate with a raw sample,
        // and where syncing stands.
        java.time.Instant now = java.time.Instant.now();
        assertThat(api.post(
                        "/api/v1/sync/health-connect",
                        user.accessToken(),
                        Map.of(
                                "sleep",
                                List.of(Map.of(
                                        "externalId",
                                        "sleep-" + user.id(),
                                        "version",
                                        "1",
                                        "startAt",
                                        now.minusSeconds(30_000).toString(),
                                        "endAt",
                                        now.minusSeconds(3_000).toString())),
                                "heartRateDays",
                                List.of(Map.of(
                                        "date", java.time.LocalDate.now().toString(), "avgBpm", 70.0, "samples", 10)),
                                "heartRateSamples",
                                List.of(Map.of("at", now.minusSeconds(600).toString(), "bpm", 70)),
                                "days",
                                List.of(Map.of(
                                        "date",
                                                java.time.LocalDate.now()
                                                        .minusDays(1)
                                                        .toString(),
                                        "asOf", now.toString(),
                                        "steps", 24,
                                        "stepsByHour", java.util.Collections.nCopies(24, 1))),
                                "types",
                                List.of(Map.of("recordType", "sleep", "changeToken", "t")))))
                .hasStatusOk();
        // Encrypting anything gives the user a data key.
        transaction.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(user.id());
            fieldCipher.encrypt(user.id(), "test.field", "anything");
        });
        return user;
    }
}
