package app.relentless.engagement;

import app.relentless.privacy.ExportContributor;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the person's own use counts (FR-DATA-01, FR-ADM-05). */
@Component
@Order(76)
class UsageExportContributor implements ExportContributor {

    private final EntityManager entityManager;

    UsageExportContributor(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String section() {
        return "usageCounts";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("""
                        select day, function, client, active, requests from usage_day
                        where user_id = :userId order by day, function, client, active
                        """)
                .setParameter("userId", userId)
                .getResultList();
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("day", r[0].toString());
            row.put("function", r[1]);
            row.put("client", r[2]);
            row.put("active", r[3]);
            row.put("requests", r[4]);
            out.add(row);
        }
        return out;
    }
}
