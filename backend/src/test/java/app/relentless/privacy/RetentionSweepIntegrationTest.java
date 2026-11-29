package app.relentless.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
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
}
