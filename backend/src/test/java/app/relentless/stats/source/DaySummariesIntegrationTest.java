package app.relentless.stats.source;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import app.relentless.support.WaitingValues;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Day summaries (stats.source.DaySummaries) give the same days as the entries, and never older ones:
 * every change marks its day, and a day that changed while it was being summed isn't kept.
 */
class DaySummariesIntegrationTest extends IntegrationTest {

    // Well in the past, so these days have closed on their own.
    private static final LocalDate D1 = LocalDate.of(2026, 3, 2);
    private static final LocalDate D2 = D1.plusDays(1);
    private static final LocalDate D3 = D1.plusDays(2);
    private static final LocalDate D9 = D1.plusDays(8);

    @Autowired
    private EntryTables tables;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestUser user;

    @BeforeEach
    void user() {
        user = Consents.consentedUser(api);
    }

    @Test
    void keptDaysReadTheSameAsTheirEntries() {
        log(
                food(D1, "Porridge", 400, 15, "PRECISE", "BREAKFAST"),
                food(D1, "Chicken and rice", 900, 60, "ESTIMATED", "DINNER"),
                activity(D1, "walk", 250, 3000),
                activity(D2, "gym", 300, null),
                food(D9, "Toast", 300, 10, "RECONSTRUCTED", "LUNCH"));
        WaitingValues.insertActivity(
                ownerJdbc(),
                user.id(),
                D2,
                Map.of("type", "device_day", "description", "Watch", "steps", 6000, "active_kcal", 400));
        WaitingValues.insertActivity(
                ownerJdbc(),
                user.id(),
                D3,
                Map.of("type", "running", "description", "Watch", "duration_min", 40, "active_kcal", 350));
        override(Map.of("date", D3, "metric", "STEPS", "mode", "ADD", "value", 2000, "reason", "Phone at home"));

        List<DayRecord> summed = days();
        assertThat(kept()).isEqualTo(9);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.day_summary where user_id = ? and record is null",
                                Integer.class,
                                user.id()))
                .isZero();

        // Read again from the kept rows, then once more with the rows gone.
        assertThat(days()).isEqualTo(summed);
        ownerJdbc().update("delete from app.day_summary where user_id = ?", user.id());
        assertThat(days()).isEqualTo(summed);
        assertThat(summed).extracting(DayRecord::date).contains(D1, D2, D3, D9);
    }

    @Test
    void aChangeMarksItsDayAndShowsOnTheNextRead() {
        log(food(D1, "Porridge", 400, 15, "PRECISE", "BREAKFAST"), food(D2, "Soup", 300, 10, "PRECISE", "LUNCH"));
        days();
        assertThat(record(D1)).isNotNull();

        log(food(D1, "Pie", 600, 20, "PRECISE", "DINNER"));
        assertThat(record(D1)).isNull();
        assertThat(record(D2)).isNotNull();

        assertThat(day(D1).nutrition().kcal()).isEqualTo(1000);
        assertThat(record(D1)).isNotNull();
        assertThat(day(D2).nutrition().kcal()).isEqualTo(300);
    }

    @Test
    void aDayChangedWhileItWasSummedWaitsForTheNextRead() {
        log(food(D1, "Porridge", 400, 15, "PRECISE", "BREAKFAST"));

        List<DayRecord> during = read(() -> {
            List<DayRecord> days = tables.days(user.id(), D1, D3);
            // Another request logs on the same day and commits before this read does.
            WaitingValues.insertActivity(
                    ownerJdbc(),
                    user.id(),
                    D1,
                    Map.of("type", "walk", "description", "Walk", "steps", 4000, "active_kcal", 150));
            return days;
        });
        assertThat(during.getFirst().deviceActiveKcal()).isNull();

        // What that read summed wasn't kept: the day is still marked.
        assertThat(record(D1)).isNull();
        assertThat(day(D1).deviceActiveKcal()).isEqualTo(150);
    }

    @Test
    void aChangeToTheActiveBurnSourceSumsKeptDaysAgain() {
        log(food(D1, "Lunch", 1500, 50, "PRECISE", "LUNCH"), activity(D1, "walk", 200, 3000));
        WaitingValues.insertActivity(
                ownerJdbc(),
                user.id(),
                D1,
                Map.of("type", "device_day", "description", "Watch", "steps", 6000, "active_kcal", 400));
        override(Map.of("date", D1, "metric", "ACTIVE_KCAL", "mode", "ADD", "value", 100, "reason", "Forgot a ride"));

        // The day's burn is the source's figure plus 100, so it moves with the setting.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "device"));
        assertThat(day(D1).deviceActiveKcal()).isEqualTo(500);
        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "logged"));
        assertThat(day(D1).deviceActiveKcal()).isEqualTo(300);
    }

    @Test
    void leavingAnEntryOutMarksItsDay() {
        String walk = api.body(log(activity(D2, "walk", 200, 3000)))
                .get("entries")
                .get(0)
                .get("id")
                .stringValue();
        assertThat(day(D2).loggedActiveKcal()).isEqualTo(200);

        override(Map.of(
                "date", D2, "metric", "ACTIVE_KCAL", "mode", "EXCLUDE", "targetEntryId", walk, "reason", "Not mine"));
        assertThat(record(D2)).isNull();
        assertThat(day(D2).loggedActiveKcal()).isNull();
    }

    @Test
    void aManagersReadKeepsNothing() {
        log(food(D1, "Porridge", 400, 15, "PRECISE", "BREAKFAST"), activity(D2, "gym", 300, null));
        ownerJdbc().update("delete from app.day_summary where user_id = ?", user.id());

        // Bound to a share, a read sees only what's shared and may write nothing of the person's.
        read(() -> {
            rowLevelSecurity.bindShare(user.id(), UUID.randomUUID());
            return tables.days(user.id(), D1, D9);
        });

        assertThat(kept()).isZero();
    }

    private DayRecord day(LocalDate date) {
        return days().stream().filter(d -> d.date().equals(date)).findFirst().orElseThrow();
    }

    private List<DayRecord> days() {
        return read(() -> tables.days(user.id(), D1, D9));
    }

    /** In a read-only transaction bound to the user, as a request reads. */
    private <T> T read(Supplier<T> reading) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setReadOnly(true);
        return tx.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return reading.get();
        });
    }

    private int kept() {
        return ownerJdbc()
                .queryForObject(
                        "select count(*) from app.day_summary where user_id = ? and date between ? and ?",
                        Integer.class,
                        user.id(),
                        D1,
                        D9);
    }

    private byte[] record(LocalDate date) {
        List<byte[]> rows = ownerJdbc()
                .query(
                        "select record from app.day_summary where user_id = ? and date = ?",
                        (rs, i) -> rs.getBytes(1),
                        user.id(),
                        date);
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private void override(Map<String, Object> body) {
        assertThat(api.post("/api/v1/overrides", user.accessToken(), body)).hasStatus2xxSuccessful();
    }

    @SafeVarargs
    private org.springframework.test.web.servlet.assertj.MvcTestResult log(Map<String, Object>... entries) {
        var result = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
        assertThat(result).hasStatus2xxSuccessful();
        return result;
    }

    private static Map<String, Object> food(
            LocalDate on, String description, int kcal, int protein, String provenance, String meal) {
        return Map.of(
                "kind", "FOOD",
                "occurredOn", on,
                "description", description,
                "provenance", provenance,
                "food", Map.of("kcal", kcal, "proteinG", protein, "mealSlot", meal));
    }

    private static Map<String, Object> activity(LocalDate on, String type, int kcal, Integer steps) {
        Map<String, Object> fields = new HashMap<>(Map.of("type", type, "activeKcal", kcal));
        if (steps != null) {
            fields.put("steps", steps);
        }
        return Map.of("kind", "ACTIVITY", "occurredOn", on, "description", type, "activity", fields);
    }
}
