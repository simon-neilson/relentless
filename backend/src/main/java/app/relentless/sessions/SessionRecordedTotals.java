package app.relentless.sessions;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.web.Problems;
import app.relentless.sessions.SessionCatalog.Source;
import app.relentless.sessions.SessionCatalog.Total;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Figures a session records for its type's recorded totals as it goes, such as how many records a
 * money check-in reviewed (FR-TRN-39, FR-MON-13). Each is held with the session's entry, so it goes
 * when the session does. Nothing here names a type or a total: they're the type's own.
 */
@Component
public class SessionRecordedTotals {

    /** The source of a figure the session itself recorded. */
    static final String SESSION_SOURCE = "session";

    private final EntityManager entityManager;
    private final SealedValues sealed;

    SessionRecordedTotals(EntityManager entityManager, SealedValues sealed) {
        this.entityManager = entityManager;
        this.sealed = sealed;
    }

    /**
     * Saves {@code figures}, by total key, for the session whose entry is {@code entryId}, replacing
     * what it recorded before. Every key must be one of the type's recorded totals.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(
            UUID userId, SessionRegistry.Type type, UUID entryId, LocalDate day, Map<String, BigDecimal> figures) {
        for (Map.Entry<String, BigDecimal> figure : figures.entrySet()) {
            Total total = type.totals().stream()
                    .filter(t -> t.key().equals(figure.getKey()) && t.from() == Source.RECORDED)
                    .findFirst()
                    .orElseThrow(() -> Problems.of(
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "This session's type records no total called " + figure.getKey() + "."));
            if (figure.getValue() == null || figure.getValue().signum() < 0) {
                throw Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "A recorded total is a number of at least nought.");
            }
            save(userId, type.id(), entryId, day, total, figure.getValue());
        }
    }

    private void save(UUID userId, UUID typeId, UUID entryId, LocalDate day, Total total, BigDecimal value) {
        // The name is encrypted, so the session's earlier figure for it is found in code.
        for (Object r : entityManager
                .createNativeQuery("""
                        select id, name from {h-schema}session_total
                        where user_id = :user and activity_entry_id = :entry
                        """)
                .setParameter("user", userId)
                .setParameter("entry", entryId)
                .getResultList()) {
            Object[] row = (Object[]) r;
            if (total.key().equals(sealed.text(userId, SessionColumns.TOTAL_NAME, row[1]))) {
                entityManager
                        .createNativeQuery("delete from {h-schema}session_total where id = :id and user_id = :user")
                        .setParameter("id", row[0])
                        .setParameter("user", userId)
                        .executeUpdate();
            }
        }
        entityManager
                .createNativeQuery("""
                        insert into {h-schema}session_total
                            (id, user_id, session_type_id, activity_entry_id, occurred_on, name, value, unit, source,
                             provenance)
                        values (:id, :user, :type, :entry, :day, :name, :value, :unit, :source, 'PRECISE')
                        """)
                .setParameter("id", UUID.randomUUID())
                .setParameter("user", userId)
                .setParameter("type", typeId)
                .setParameter("entry", entryId)
                .setParameter("day", day)
                .setParameter("name", sealed.seal(userId, SessionColumns.TOTAL_NAME, total.key()))
                .setParameter("value", sealed.seal(userId, SessionColumns.TOTAL_VALUE, value.toPlainString()))
                .setParameter("unit", sealed.seal(userId, SessionColumns.TOTAL_UNIT, total.unit()))
                .setParameter("source", SESSION_SOURCE)
                .executeUpdate();
    }
}
