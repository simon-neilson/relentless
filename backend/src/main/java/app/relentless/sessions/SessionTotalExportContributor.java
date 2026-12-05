package app.relentless.sessions;

import app.relentless.common.crypto.SealedValues;
import app.relentless.privacy.ExportContributor;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the totals sources brought for your session types (FR-SRC-04, FR-SRC-05, FR-DATA-01). */
@Component
@Order(82)
class SessionTotalExportContributor implements ExportContributor {

    private final EntityManager entityManager;
    private final SealedValues sealed;

    SessionTotalExportContributor(EntityManager entityManager, SealedValues sealed) {
        this.entityManager = entityManager;
        this.sealed = sealed;
    }

    @Override
    public String section() {
        return "sessionTotals";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        List<?> rows = entityManager
                .createNativeQuery("""
                        select st.key, t.occurred_on, t.name, t.value, t.unit, t.source, t.provenance,
                            t.activity_entry_id, t.updated_at
                        from {h-schema}session_total t
                        join {h-schema}session_type st on st.id = t.session_type_id
                        where t.user_id = :user
                        order by t.occurred_on, st.key
                        """)
                .setParameter("user", userId)
                .getResultList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object r : rows) {
            Object[] row = (Object[]) r;
            Map<String, Object> total = new LinkedHashMap<>();
            total.put("type", row[0]);
            total.put("date", String.valueOf(row[1]));
            total.put("total", sealed.text(userId, SessionColumns.TOTAL_NAME, row[2]));
            total.put("value", sealed.decimal(userId, SessionColumns.TOTAL_VALUE, row[3]));
            total.put("unit", sealed.text(userId, SessionColumns.TOTAL_UNIT, row[4]));
            total.put("source", row[5]);
            total.put("provenance", row[6]);
            total.put("sessionEntryId", row[7] == null ? null : row[7].toString());
            total.put("readAt", String.valueOf(row[8]));
            out.add(total);
        }
        // By day, type and then total, as the database ordered them before the names were encrypted.
        out.sort(Comparator.comparing((Map<String, Object> t) -> (String) t.get("date"))
                .thenComparing(t -> (String) t.get("type"))
                .thenComparing(t -> (String) t.get("total")));
        return out;
    }
}
