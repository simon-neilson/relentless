package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import tools.jackson.databind.JsonNode;

/**
 * Conversations past their retention period are kept as the person read them, and the nightly
 * sweep then deletes their messages (SPEC §9.5, D68).
 */
class ConversationArchiveIntegrationTest extends IntegrationTest {

    @Autowired
    ConversationArchive archive;

    @Test
    void anOldConversationIsKeptAsReadAndItsMessagesGo() throws IOException {
        TestUser user = api.registerUser();
        UUID old = conversationAged(user.id(), "13 months");
        message(user.id(), old, 0, "USER", "Had porridge for breakfast", "13 months");
        message(user.id(), old, 1, "ASSISTANT", "Logged it.", "13 months");
        UUID recent = conversationAged(user.id(), "2 months");
        message(user.id(), recent, 0, "USER", "A walk at lunch", "2 months");

        assertThat(archive.archive(user.id())).isEqualTo(1);
        sweep();

        assertThat(messages(old)).isZero();
        assertThat(messages(recent)).isEqualTo(1);
        JsonNode ai = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("ai");
        assertThat(ai.get("archivedConversations")).hasSize(1);
        assertThat(ai.get("archivedConversations").get(0).get("transcript").stringValue())
                .isEqualTo("Person: Had porridge for breakfast\nCoach: Logged it.");
        assertThat(ai.get("conversations")).hasSize(1);
        // Already archived: nothing more to do.
        assertThat(archive.archive(user.id())).isZero();
    }

    @Test
    void theRetentionPeriodIsTheirSetting() {
        TestUser user = api.registerUser();
        ownerJdbc()
                .update(
                        "insert into app.setting (id, user_id, key, value) values (?, ?, 'conversations.retentionMonths',"
                                + " '1'::jsonb)",
                        UUID.randomUUID(),
                        user.id());
        UUID twoMonths = conversationAged(user.id(), "2 months");
        message(user.id(), twoMonths, 0, "USER", "A walk at lunch", "2 months");

        assertThat(archive.archive(user.id())).isEqualTo(1);
    }

    @Test
    void aConversationWithARecentMessageIsKept() {
        TestUser user = api.registerUser();
        UUID longRunning = conversationAged(user.id(), "13 months");
        message(user.id(), longRunning, 0, "USER", "Started a block", "13 months");
        message(user.id(), longRunning, 1, "USER", "Week two done", "1 day");

        assertThat(archive.archive(user.id())).isZero();
    }

    private UUID conversationAged(UUID user, String age) {
        UUID id = UUID.randomUUID();
        ownerJdbc()
                .update(
                        "insert into app.conversation (id, user_id, task, status, day, created_at, updated_at)"
                                + " values (?, ?, 'assistant', 'CLOSED', (now() - ?::interval)::date,"
                                + " now() - ?::interval, now() - ?::interval)",
                        id,
                        user,
                        age,
                        age,
                        age);
        return id;
    }

    /** A message waiting to be encrypted (format 0), as made-up text. */
    private void message(UUID user, UUID conversation, int seq, String role, String text, String age) {
        ownerJdbc()
                .update(
                        "insert into app.conversation_message (id, user_id, conversation_id, seq, role, content,"
                                + " display_text, created_at, updated_at) values (?, ?, ?, ?, ?,"
                                + " '\\x00'::bytea || convert_to('{\"role\":\"user\",\"content\":\"x\"}', 'UTF8'),"
                                + " '\\x00'::bytea || convert_to(?, 'UTF8'), now() - ?::interval, now() - ?::interval)",
                        UUID.randomUUID(),
                        user,
                        conversation,
                        seq,
                        role,
                        text,
                        age,
                        age);
    }

    private static int messages(UUID conversation) {
        return ownerJdbc()
                .queryForObject(
                        "select count(*) from app.conversation_message where conversation_id = ?",
                        Integer.class,
                        conversation);
    }

    private static void sweep() throws IOException {
        Resource[] rules = new PathMatchingResourcePatternResolver().getResources("classpath:db/retention/*.sql");
        Arrays.stream(rules)
                .sorted(Comparator.comparing(Resource::getFilename))
                .forEach(rule ->
                        new ResourceDatabasePopulator(rule).execute(ownerJdbc().getDataSource()));
    }
}
