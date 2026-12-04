package app.relentless.problems;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Exports the person's own problem reports and Something's off notes, with any screenshot still kept
 * (FR-DATA-01, FR-ADM-16).
 */
@Component
@Order(91)
class ProblemsExportContributor implements app.relentless.privacy.ExportContributor {

    private final EntityManager entityManager;
    private final ProblemReports reports;

    ProblemsExportContributor(EntityManager entityManager, ProblemReports reports) {
        this.entityManager = entityManager;
        this.reports = reports;
    }

    @Override
    public String section() {
        return "problemReports";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        @SuppressWarnings("unchecked")
        List<Object[]> problems = entityManager
                .createNativeQuery("""
                        select day, kind, client, build, screen, detail, count, first_at, last_at
                        from problem_report where user_id = :userId order by first_at
                        """)
                .setParameter("userId", userId)
                .getResultList();
        List<Map<String, Object>> problemRows = new ArrayList<>(problems.size());
        for (Object[] r : problems) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("day", r[0].toString());
            row.put("kind", r[1]);
            row.put("client", r[2]);
            row.put("build", r[3]);
            row.put("screen", r[4]);
            row.put("detail", r[5]);
            row.put("count", r[6]);
            row.put("firstAt", instant(r[7]));
            row.put("lastAt", instant(r[8]));
            problemRows.add(row);
        }
        @SuppressWarnings("unchecked")
        List<Object[]> notes = entityManager
                .createNativeQuery("""
                        select at, client, build, screen, words, screenshot
                        from feedback_note where user_id = :userId order by at
                        """)
                .setParameter("userId", userId)
                .getResultList();
        List<Map<String, Object>> noteRows = new ArrayList<>(notes.size());
        for (Object[] r : notes) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("at", instant(r[0]));
            row.put("client", r[1]);
            row.put("build", r[2]);
            row.put("screen", r[3]);
            row.put("words", r[4] == null ? "" : reports.openWords(userId, (byte[]) r[4]));
            // The screenshot they sent, while it's kept (30 days), as a base64 JPEG.
            if (r[5] != null) {
                row.put("screenshotJpeg", Base64.getEncoder().encodeToString(reports.openScreenshot(userId, (byte[])
                        r[5])));
            }
            noteRows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("problems", problemRows);
        out.put("somethingOff", noteRows);
        return out;
    }

    private static String instant(Object value) {
        if (value instanceof Instant instant) {
            return instant.toString();
        }
        if (value instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant().toString();
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant().toString();
        }
        return String.valueOf(value);
    }
}
