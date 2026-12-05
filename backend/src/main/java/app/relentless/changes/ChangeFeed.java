package app.relentless.changes;

import app.relentless.common.db.RowLevelSecurity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads what changed since a cursor (SPEC §8.10, FR-SYNC-03). The notes are written by triggers on
 * the records' own tables, and numbered as each change commits (migration V202612052300), so a
 * later commit always has a larger number.
 */
@Service
public class ChangeFeed {

    /** The most records one answer lists, unless one change touched more. */
    static final int PAGE = 500;

    private final JdbcTemplate jdbc;
    private final RowLevelSecurity rowLevelSecurity;

    ChangeFeed(JdbcTemplate jdbc, RowLevelSecurity rowLevelSecurity) {
        this.jdbc = jdbc;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /**
     * What changed for the person since {@code since}. With no cursor, nothing yet, and where to start
     * from: an app asks once it has loaded what it shows.
     */
    @Transactional(readOnly = true)
    public ChangesApi.SyncChanges since(UUID userId, @Nullable Long since, @Nullable Integer limit) {
        rowLevelSecurity.bindUser(userId);
        long[] counter = jdbc.query(
                "select seq, swept_through from sync_counter where user_id = ?",
                rs -> rs.next() ? new long[] {rs.getLong(1), rs.getLong(2)} : new long[] {0, 0},
                userId);
        long current = counter[0];
        long sweptThrough = counter[1];
        if (since == null) {
            return new ChangesApi.SyncChanges(List.of(), current, false, false);
        }
        // Ahead of the counter (the data was restored), or behind what the sweep removed.
        if (since > current || since < sweptThrough) {
            return new ChangesApi.SyncChanges(List.of(), current, false, true);
        }
        int page = limit == null ? PAGE : Math.clamp(limit, 1, PAGE);
        List<Row> rows = jdbc.query(
                """
                select kind, record_id, parent_id, seq, deleted from sync_change
                where user_id = ? and seq > ?
                order by seq, kind, record_id
                limit ?
                """,
                (rs, i) -> new Row(
                        rs.getString(1),
                        rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class),
                        rs.getLong(4),
                        rs.getBoolean(5)),
                userId,
                since,
                page + 1);
        if (rows.size() <= page) {
            // Everything up to the counter read first has committed, so nothing below it is missed.
            long cursor =
                    Math.max(current, rows.isEmpty() ? since : rows.getLast().seq());
            return new ChangesApi.SyncChanges(changes(rows), cursor, false, false);
        }
        // More than a page. All of one change's records share a number, so a page never ends inside
        // one: it stops before it, or, if one change alone fills the page, lists all of that change.
        long boundary = rows.get(page - 1).seq();
        if (rows.get(page).seq() != boundary) {
            return new ChangesApi.SyncChanges(changes(rows.subList(0, page)), boundary, true, false);
        }
        List<Row> before = rows.stream().filter(r -> r.seq() < boundary).toList();
        if (!before.isEmpty()) {
            return new ChangesApi.SyncChanges(changes(before), before.getLast().seq(), true, false);
        }
        List<Row> whole = jdbc.query(
                """
                select kind, record_id, parent_id, seq, deleted from sync_change
                where user_id = ? and seq = ?
                order by kind, record_id
                """,
                (rs, i) -> new Row(
                        rs.getString(1),
                        rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class),
                        rs.getLong(4),
                        rs.getBoolean(5)),
                userId,
                boundary);
        return new ChangesApi.SyncChanges(changes(whole), boundary, boundary < current, false);
    }

    private static List<ChangesApi.RecordChange> changes(List<Row> rows) {
        List<ChangesApi.RecordChange> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            out.add(new ChangesApi.RecordChange(r.kind(), r.id(), r.parentId(), r.seq(), r.deleted()));
        }
        return out;
    }

    private record Row(String kind, UUID id, @Nullable UUID parentId, long seq, boolean deleted) {}
}
