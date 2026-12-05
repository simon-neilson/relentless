package app.relentless.support;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test rows written straight to the database, with sealed columns (SPEC FR-KEY-01) holding values
 * as they wait to be encrypted: a 0 byte, then the value as text. The app reads them as it reads
 * values the migrations moved across.
 */
public final class WaitingValues {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Set<String> SEALED_ACTIVITY = Set.of(
            "type",
            "description",
            "duration_min",
            "steps",
            "distance_km",
            "active_kcal",
            "source_app",
            "source_device",
            "confidence",
            "assumptions");

    private WaitingValues() {}

    /** A value as a sealed column holds it before it's encrypted. */
    public static byte[] of(Object value) {
        if (value == null) {
            return null;
        }
        String text = value instanceof List<?> list ? JSON.writeValueAsString(list) : value.toString();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        byte[] stored = new byte[bytes.length + 1];
        System.arraycopy(bytes, 0, stored, 1, bytes.length);
        return stored;
    }

    /**
     * Inserts an activity entry as a device would have, from a synced source, precise and certain
     * unless the values say otherwise.
     */
    public static void insertActivity(JdbcTemplate owner, UUID userId, LocalDate on, Map<String, Object> values) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", UUID.randomUUID());
        row.put("user_id", userId);
        row.put("occurred_on", on);
        row.put("source", "HEALTH_CONNECT");
        row.put("provenance", "PRECISE");
        row.put("confidence", 1);
        row.put("assumptions", List.of());
        row.putAll(values);
        List<Object> args = new ArrayList<>();
        row.forEach((column, value) -> args.add(SEALED_ACTIVITY.contains(column) ? of(value) : value));
        owner.update(
                "insert into app.activity_entry (" + String.join(", ", row.keySet()) + ") values ("
                        + String.join(", ", java.util.Collections.nCopies(row.size(), "?")) + ")",
                args.toArray());
    }
}
