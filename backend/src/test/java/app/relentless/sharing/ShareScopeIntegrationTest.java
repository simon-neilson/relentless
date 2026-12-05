package app.relentless.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import app.relentless.training.TrainedPerson;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The database holds a manager's reads to the share (FR-SHR-07, D74): bound to a share, row-level
 * security shows only what it allows, whatever the query, and nothing can be written but the look.
 * All figures are made up.
 */
class ShareScopeIntegrationTest extends IntegrationTest {

    private static final List<String> TRAINING =
            List.of("workout_session", "workout_exercise", "set_entry", "session_category", "exercise", "block");

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void everyTableWithRowLevelSecurityHasAShareScope() {
        // Deny by default: a table added later without one fails here.
        assertThat(ownerJdbc().queryForList("""
                                select c.relname from pg_class c
                                join pg_namespace n on n.oid = c.relnamespace
                                where n.nspname = 'app' and c.relkind = 'r' and c.relrowsecurity
                                  and not exists (select 1 from pg_policy p
                                                  where p.polrelid = c.oid and p.polname = 'share_scope')
                                """, String.class)).isEmpty();
    }

    @Test
    void boundToAShareOnlyTheSharedCategoriesSessionsShow() {
        Shared shared = share(false);

        Map<String, Integer> own = counts(shared.person, null, TRAINING);
        Map<String, Integer> seen = counts(shared.person, shared.shareId, TRAINING);
        assertThat(own.values()).allMatch(n -> n > 0);
        // Every session of the shared category, with its exercises and sets.
        for (String table : List.of("workout_session", "workout_exercise", "set_entry", "block")) {
            assertThat(seen.get(table)).as(table).isEqualTo(own.get(table));
        }
        // Only the shared category; the exercises done or planned in its sessions.
        assertThat(seen.get("session_category")).isOne().isLessThan(own.get("session_category"));
        assertThat(seen.get("exercise")).isPositive();

        // The person stops sharing the category: the same queries find nothing.
        ownerJdbc().update("update app.share set categories = '{}' where id = ?", shared.shareId);
        assertThat(counts(shared.person, shared.shareId, TRAINING).values()).containsOnly(0);
    }

    @Test
    void everythingElseShowsNothingAndBodyMeasurementsOnlyWhenShared() {
        Shared shared = share(false);
        logWeight(shared.person.user, 81.4);
        List<String> other = List.of("measurement", "consent", "refresh_token", "audit_event");
        Map<String, Integer> own = counts(shared.person, null, other);
        assertThat(own.values()).allMatch(n -> n > 0);

        Map<String, Integer> seen = counts(shared.person, shared.shareId, other);
        assertThat(seen.values()).containsOnly(0);

        ownerJdbc().update("update app.share set body = true where id = ?", shared.shareId);
        assertThat(counts(shared.person, shared.shareId, List.of("measurement")).get("measurement"))
                .isEqualTo(own.get("measurement"));
    }

    @Test
    void anEndedShareShowsNothing() {
        Shared shared = share(true);
        ownerJdbc().update("update app.share set ended_at = now(), ended_by = 'PERSON' where id = ?", shared.shareId);

        assertThat(counts(shared.person, shared.shareId, TRAINING).values()).containsOnly(0);
        assertThat(counts(shared.person, shared.shareId, List.of("measurement")).get("measurement"))
                .isZero();
    }

    @Test
    void boundToAShareNothingCanBeWritten() {
        Shared shared = share(false);

        assertThatThrownBy(() -> bound(
                        shared.person,
                        shared.shareId,
                        () -> jdbc.update(
                                "update app.workout_session set updated_at = now() where user_id = ?",
                                shared.person.user.id())))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> bound(
                        shared.person,
                        shared.shareId,
                        () -> jdbc.update(
                                "insert into app.setting (id, user_id, key, value) values (gen_random_uuid(), ?, 'share.scope.test', '1')",
                                shared.person.user.id())))
                .isInstanceOf(DataAccessException.class);
        // Unbound from the share, the person's own policies apply as ever.
        assertThat(bound(
                        shared.person,
                        null,
                        () -> jdbc.update(
                                "update app.workout_session set updated_at = now() where user_id = ?",
                                shared.person.user.id())))
                .isEqualTo(1);
    }

    @Test
    void boundToAShareNothingCanRebindAwayFromIt() {
        Shared shared = share(false);
        TestUser someoneElse = api.registerUser();
        UUID person = shared.person.user.id();

        bound(shared.person, shared.shareId, () -> {
            // Rebinding to the person would show their whole data; to anyone else, theirs.
            assertThatThrownBy(() -> rowLevelSecurity.bindUser(person)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> rowLevelSecurity.bindUser(someoneElse.id()))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(rowLevelSecurity.boundTo(person, shared.shareId)).isTrue();
            // Still only the shared category, of the person's several.
            assertThat(jdbc.queryForObject("select count(*) from app.session_category", Integer.class))
                    .isOne();
            // Only the sharing feature leaves a share, to return to the manager's own rows.
            rowLevelSecurity.leaveShare(person);
            assertThat(rowLevelSecurity.boundTo(person, shared.shareId)).isFalse();
            rowLevelSecurity.bindUser(person);
            return null;
        });
    }

    // --- Helpers ---

    private record Shared(TrainedPerson person, UUID shareId) {}

    private Shared share(boolean body) {
        TestUser manager = api.registerUser();
        ownerJdbc()
                .queryForObject(
                        "select app.grant_manager(?, ?, ?)",
                        String.class,
                        manager.email(),
                        "Coach",
                        "Personal trainer");
        assertThat(api.post("/api/v1/me/manager/terms", manager.accessToken(), Map.of("version", 1)))
                .hasStatusOk();
        String code = api.body(api.post(
                        "/api/v1/people/code",
                        manager.accessToken(),
                        Map.of("categoryKeys", List.of("workout"), "body", body)))
                .get("code")
                .stringValue();
        TrainedPerson person = TrainedPerson.withPushAt(api, Instant.now().minus(Duration.ofHours(2)));
        String category = null;
        for (var choice : api.body(
                        api.post("/api/v1/me/shares/preview", person.user.accessToken(), Map.of("code", code)))
                .get("categories")) {
            if (choice.get("asked").booleanValue()) {
                category = choice.get("id").stringValue();
            }
        }
        String shareId = api.body(api.post(
                        "/api/v1/me/shares",
                        person.user.accessToken(),
                        Map.of("code", code, "categoryIds", List.of(category), "body", body)))
                .get("id")
                .stringValue();
        return new Shared(person, UUID.fromString(shareId));
    }

    private void logWeight(TestUser user, double kg) {
        var local = Instant.now().minus(Duration.ofHours(1)).atZone(ZoneId.of("Australia/Sydney"));
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind", "MEASUREMENT",
                                        "occurredOn", LocalDate.from(local).toString(),
                                        "time", local.toLocalTime().withNano(0).toString(),
                                        "measurement", Map.of("typeKey", "weight", "value", kg))))))
                .hasStatus(HttpStatus.CREATED);
    }

    /** How many rows each table shows, bound to the person, and to the share if one is given. */
    private Map<String, Integer> counts(TrainedPerson person, UUID shareId, List<String> tables) {
        return bound(person, shareId, () -> {
            Map<String, Integer> counts = new java.util.TreeMap<>();
            for (String table : tables) {
                counts.put(table, jdbc.queryForObject("select count(*) from app." + table, Integer.class));
            }
            return counts;
        });
    }

    private <T> T bound(TrainedPerson person, UUID shareId, java.util.function.Supplier<T> work) {
        Function<UUID, Void> bind = userId -> {
            if (shareId == null) {
                rowLevelSecurity.bindUser(userId);
            } else {
                rowLevelSecurity.bindShare(userId, shareId);
                rowLevelSecurity.shareCoversUntyped(true);
            }
            return null;
        };
        return new TransactionTemplate(transactionManager).execute(status -> {
            bind.apply(person.user.id());
            return work.get();
        });
    }
}
