package app.relentless.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.WaitingValues;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The nightly retention sweep (§9.5): the rules in {@code db/retention}, run the way {@code
 * infra/retention-sweep.sh} runs them, as the table owner against the migrated schema.
 */
class RetentionSweepIntegrationTest extends IntegrationTest {

    private static final Pattern COMMENT = Pattern.compile("--[^\n]*");
    private static final Pattern RETURNING = Pattern.compile("\\breturning\\b");

    private final JdbcTemplate owner = ownerJdbc();

    @Test
    void auditEventsAreKeptForTwentyFourMonths() throws IOException {
        UUID expired = auditEventAged("25 months");
        UUID kept = auditEventAged("23 months");

        sweep();

        assertThat(exists(expired)).isFalse();
        assertThat(exists(kept)).isTrue();
    }

    @Test
    void sweepingTwiceIsHarmless() throws IOException {
        UUID kept = auditEventAged("1 day");

        sweep();
        sweep();

        assertThat(exists(kept)).isTrue();
    }

    @Test
    void heartRateSamplesGoAfterTheirSettingEvenWithoutASync() throws IOException {
        UUID byDefault = user();
        UUID keepsAWeek = user();
        owner.update(
                "insert into app.setting (id, user_id, key, value) values (?, ?, 'sync.hrRawRetentionDays', '7'::jsonb)",
                UUID.randomUUID(),
                keepsAWeek);
        sampleAged(byDefault, "31 days");
        sampleAged(byDefault, "29 days");
        sampleAged(keepsAWeek, "8 days");
        sampleAged(keepsAWeek, "6 days");

        sweep();

        assertThat(sampleAges(byDefault)).containsExactly(29);
        assertThat(sampleAges(keepsAWeek)).containsExactly(6);
    }

    @Test
    void daysOfHeartRateSamplesGoOnceTheirDayIsOutsideTheSetting() throws IOException {
        UUID byDefault = user();
        UUID keepsNone = user();
        owner.update(
                "insert into app.setting (id, user_id, key, value) values (?, ?, 'sync.hrRawRetentionDays', '0'::jsonb)",
                UUID.randomUUID(),
                keepsNone);
        dayAged(byDefault, 32);
        dayAged(byDefault, 29);
        dayAged(keepsNone, 0);

        sweep();

        assertThat(owner.queryForList(
                        "select current_date - date from app.hr_sample_day where user_id = ?",
                        Integer.class,
                        byDefault))
                .containsExactly(29);
        assertThat(owner.queryForList("select date from app.hr_sample_day where user_id = ?", Object.class, keepsNone))
                .isEmpty();
    }

    @Test
    void theUsageLedgerIsKeptForTwentyFourMonths() throws IOException {
        UUID user = user();
        UUID expired = ledgerRowAged(user, "25 months");
        UUID kept = ledgerRowAged(user, "23 months");

        sweep();

        assertThat(owner.queryForList("select id from app.usage_ledger where user_id = ?", UUID.class, user))
                .containsExactly(kept)
                .doesNotContain(expired);
    }

    @Test
    void replacedSignInTokensGoAfterNinetyDaysAndExpiredOnesAfterThirty() throws IOException {
        UUID user = user();
        UUID live = tokenRow(user, null, "300 days");
        UUID replacedLongAgo = tokenRow(user, "91 days", "200 days");
        UUID replacedRecently = tokenRow(user, "89 days", "200 days");
        UUID expiredLongAgo = tokenRow(user, null, "-31 days");
        UUID expiredRecently = tokenRow(user, null, "-29 days");

        sweep();

        assertThat(owner.queryForList("select id from app.refresh_token where user_id = ?", UUID.class, user))
                .containsExactlyInAnyOrder(live, replacedRecently, expiredRecently)
                .doesNotContain(replacedLongAgo, expiredLongAgo);
    }

    @Test
    void somethingOffScreenshotsAreErasedAfterThirtyDaysAndTheNoteStays() throws IOException {
        UUID user = user();
        UUID old = noteWithScreenshotAged(user, "31 days");
        UUID recent = noteWithScreenshotAged(user, "29 days");

        sweep();

        assertThat(owner.queryForObject(
                        "select screenshot is null and screenshot_ref is null from app.feedback_note where id = ?",
                        Boolean.class,
                        old))
                .isTrue();
        assertThat(owner.queryForObject(
                        "select screenshot is not null from app.feedback_note where id = ?", Boolean.class, recent))
                .isTrue();
    }

    /** The job's log shows what psql prints, so a rule must only ever print a row count. */
    @Test
    void rulesOnlyDeleteOrUpdateAndReturnNoRows() throws IOException {
        assertThat(rules()).isNotEmpty();
        for (Resource rule : rules()) {
            String sql = COMMENT.matcher(
                            rule.getContentAsString(StandardCharsets.UTF_8).toLowerCase())
                    .replaceAll("");
            List<String> statements = Arrays.stream(sql.split(";"))
                    .map(String::strip)
                    .filter(statement -> !statement.isEmpty())
                    .toList();
            assertThat(statements).as(rule.getFilename()).isNotEmpty().allSatisfy(statement -> {
                assertThat(statement).matches("(?s)(delete from|update) app\\..*");
                assertThat(RETURNING.matcher(statement).find()).isFalse();
            });
        }
    }

    private void sweep() throws IOException {
        for (Resource rule : rules()) {
            new ResourceDatabasePopulator(rule).execute(owner.getDataSource());
        }
    }

    private static List<Resource> rules() throws IOException {
        Resource[] found = new PathMatchingResourcePatternResolver().getResources("classpath:db/retention/*.sql");
        return Arrays.stream(found)
                .sorted(Comparator.comparing(Resource::getFilename))
                .toList();
    }

    private UUID auditEventAged(String age) {
        UUID id = UUID.randomUUID();
        owner.update(
                "insert into app.audit_event (id, actor, action, at) values (?, 'SYSTEM', 'RETENTION_TEST', now() - ?::interval)",
                id,
                age);
        return id;
    }

    private boolean exists(UUID id) {
        return Boolean.TRUE.equals(
                owner.queryForObject("select exists (select from app.audit_event where id = ?)", Boolean.class, id));
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        owner.update(
                "insert into app.app_user (id, email, password_hash, status, timezone, units, week_start)"
                        + " values (?, ?, 'x', 'ACTIVE', 'UTC', 'METRIC', 'MONDAY')",
                id,
                "retention-" + id + "@example.com");
        return id;
    }

    private UUID noteWithScreenshotAged(UUID user, String age) {
        UUID id = UUID.randomUUID();
        owner.update(
                "insert into app.feedback_note (id, user_id, client, at, screenshot, screenshot_ref)"
                        + " values (?, ?, 'android', now() - ?::interval, '\\x01'::bytea, ?)",
                id,
                user,
                age,
                id.toString().replace("-", "").substring(0, 22));
        return id;
    }

    private void sampleAged(UUID user, String age) {
        owner.update(
                "insert into app.hr_sample (user_id, at, bpm) values (?, now() - ?::interval, ?)",
                user,
                age,
                WaitingValues.of(60));
    }

    private List<Integer> sampleAges(UUID user) {
        return owner.queryForList(
                "select extract(day from now() - at)::int from app.hr_sample where user_id = ? order by at",
                Integer.class,
                user);
    }

    private UUID ledgerRowAged(UUID user, String age) {
        UUID id = UUID.randomUUID();
        owner.update(
                "insert into app.usage_ledger (id, user_id, task, model, input_tokens, output_tokens,"
                        + " cache_read_tokens, cache_write_tokens, est_cost_aud, latency_ms, escalated, at)"
                        + " values (?, ?, 'assistant', 'test-model', 0, 0, 0, 0, 0, 0, false, now() - ?::interval)",
                id,
                user,
                age);
        return id;
    }

    /** A refresh token revoked {@code revokedAgo} (null: still live) and expiring in {@code expiresIn}. */
    private UUID tokenRow(UUID user, String revokedAgo, String expiresIn) {
        UUID id = UUID.randomUUID();
        owner.update(
                "insert into app.refresh_token (id, user_id, token_hash, family_id, expires_at, revoked_at)"
                        + " values (?, ?, ?, ?, now() + ?::interval, now() - ?::interval)",
                id,
                user,
                id.toString().getBytes(StandardCharsets.UTF_8),
                UUID.randomUUID(),
                expiresIn,
                revokedAgo);
        return id;
    }

    private void dayAged(UUID user, int days) {
        owner.update(
                "insert into app.hr_sample_day (user_id, date, samples, first_at, last_at)"
                        + " values (?, current_date - ?, ?, now(), now())",
                user,
                days,
                WaitingValues.of(60));
    }
}
