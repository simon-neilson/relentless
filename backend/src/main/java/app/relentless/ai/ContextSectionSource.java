package app.relentless.ai;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.sql.Array;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reads context sections for prompts straight from {@code context_section}, read-only, so the AI
 * core doesn't depend on the context package's internals. Sensitive sections are decrypted with the
 * field cipher, and each prompt that includes one records an audit event (SPEC §9.2).
 */
@Component
// INTEGRATION(M3): could read through a public ContextService method instead of SQL, if M3 adds one.
class ContextSectionSource implements ContextSource {

    /** The name {@code ContextService} encrypts sensitive bodies under. */
    private static final String BODY_FIELD = "context_section.body_md";

    private final JdbcTemplate jdbc;
    private final FieldCipher cipher;
    private final AuditService audit;

    ContextSectionSource(JdbcTemplate jdbc, FieldCipher cipher, AuditService audit) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.audit = audit;
    }

    @Override
    public List<ContextBlock> sectionsFor(UUID userId, String task, List<String> scope, LocalDate date) {
        List<Row> rows = jdbc.query(
                """
                select type, title, valid_from, valid_to, body_md, body_encrypted, task_scope
                from context_section
                where user_id = ? and status = 'ACTIVE' and body_md <> ''
                  and (valid_from is null or valid_from <= ?) and (valid_to is null or valid_to >= ?)
                order by type
                """,
                (rs, i) -> new Row(
                        rs.getString("type"),
                        rs.getString("title"),
                        rs.getObject("valid_from", LocalDate.class),
                        rs.getObject("valid_to", LocalDate.class),
                        rs.getString("body_md"),
                        rs.getBoolean("body_encrypted"),
                        strings(rs.getArray("task_scope"))),
                userId,
                date,
                date);
        List<Row> included = rows.stream()
                .filter(r -> scope == null ? r.taskScope().contains(task) : scope.contains(r.type()))
                .toList();
        if (included.stream().anyMatch(Row::encrypted)) {
            audit.record(userId, AuditActor.SYSTEM, AuditAction.SENSITIVE_CONTEXT_READ, "prompt", null);
        }
        return included.stream()
                .map(r -> new ContextBlock(
                        r.type(),
                        r.title(),
                        r.validFrom(),
                        r.validTo(),
                        r.encrypted() ? cipher.decrypt(userId, BODY_FIELD, r.body()) : r.body()))
                .toList();
    }

    private static List<String> strings(Array array) throws java.sql.SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    private record Row(
            String type,
            String title,
            LocalDate validFrom,
            LocalDate validTo,
            String body,
            boolean encrypted,
            List<String> taskScope) {}
}
