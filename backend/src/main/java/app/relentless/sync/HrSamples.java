package app.relentless.sync;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Raw heart-rate samples. Plain SQL rather than JPA: there are many a day, and they're only ever
 * added in bulk, swept by age and deleted. Runs in the caller's transaction, so row-level security
 * applies.
 */
@Repository
class HrSamples {

    private final JdbcTemplate jdbc;

    HrSamples(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds samples, replacing any at the same instant. */
    void upsert(UUID userId, List<Sample> samples) {
        jdbc.batchUpdate("""
                insert into hr_sample (user_id, at, bpm) values (?, ?, ?)
                on conflict (user_id, at) do update set bpm = excluded.bpm, updated_at = now()
                """, samples, 500, (statement, sample) -> {
            statement.setObject(1, userId);
            statement.setTimestamp(2, Timestamp.from(sample.at()));
            statement.setShort(3, (short) sample.bpm());
        });
    }

    /** Deletes samples from before a time (the retention sweep), and says how many. */
    int deleteBefore(UUID userId, Instant before) {
        return jdbc.update("delete from hr_sample where user_id = ? and at < ?", userId, Timestamp.from(before));
    }

    int deleteAll(UUID userId) {
        return jdbc.update("delete from hr_sample where user_id = ?", userId);
    }

    List<Sample> all(UUID userId) {
        return jdbc.query(
                "select at, bpm from hr_sample where user_id = ? order by at",
                (row, n) -> new Sample(row.getTimestamp("at").toInstant(), row.getInt("bpm")),
                userId);
    }

    record Sample(Instant at, int bpm) {}
}
