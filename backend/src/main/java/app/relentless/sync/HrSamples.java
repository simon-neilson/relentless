package app.relentless.sync;

import app.relentless.common.crypto.SealedValues;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Raw heart-rate samples, one row per person per UTC day ({@code hr_sample_day}, D68): the day's
 * samples are one sealed value ({@link HrPack}), so a sample costs a few bytes rather than a row.
 * Plain SQL rather than JPA, in the caller's transaction, so row-level security applies. The first and
 * last sample times stay readable, as they key the row and the retention sweep.
 *
 * <p>Rows of the old table, {@code hr_sample}, a row per sample, are read alongside and deleted with
 * the new ones until its window empties it.
 */
// INTEGRATION(sync): once hr_sample's 30-day window has passed after this ships (from 10 January
// 2027), drop the table and the legacy reads and deletes below.
@Repository
class HrSamples {

    static final String SAMPLES = "hr_sample_day.samples";
    static final String LEGACY_BPM = "hr_sample.bpm";

    private final JdbcTemplate jdbc;
    private final SealedValues sealed;

    HrSamples(JdbcTemplate jdbc, SealedValues sealed) {
        this.jdbc = jdbc;
        this.sealed = sealed;
    }

    /** Adds samples, replacing any at the same instant. */
    void upsert(UUID userId, List<Sample> samples) {
        Map<LocalDate, List<Sample>> byDay =
                samples.stream().collect(Collectors.groupingBy(s -> day(s.at()), TreeMap::new, Collectors.toList()));
        byDay.forEach((date, added) -> {
            TreeMap<Instant, Sample> merged = new TreeMap<>();
            day(userId, date).forEach(s -> merged.put(s.at(), s));
            added.forEach(s -> merged.put(s.at(), s));
            List<Sample> sorted = new ArrayList<>(merged.values());
            jdbc.update(
                    """
                    insert into hr_sample_day (user_id, date, samples, first_at, last_at) values (?, ?, ?, ?, ?)
                    on conflict (user_id, date) do update
                    set samples = excluded.samples, first_at = excluded.first_at, last_at = excluded.last_at,
                        updated_at = now()
                    """,
                    userId,
                    date,
                    sealed.seal(userId, SAMPLES, HrPack.pack(sorted)),
                    Timestamp.from(sorted.getFirst().at()),
                    Timestamp.from(sorted.getLast().at()));
        });
    }

    /**
     * Deletes the days before the one {@code before} falls in (the retention sweep), so up to a day
     * more is kept, and the old table's samples before it. Says how many rows went.
     */
    int deleteBefore(UUID userId, Instant before) {
        return jdbc.update("delete from hr_sample_day where user_id = ? and date < ?", userId, day(before))
                + jdbc.update("delete from hr_sample where user_id = ? and at < ?", userId, Timestamp.from(before));
    }

    int deleteAll(UUID userId) {
        return jdbc.update("delete from hr_sample_day where user_id = ?", userId)
                + jdbc.update("delete from hr_sample where user_id = ?", userId);
    }

    /** Every sample kept, in time order; a day's packed sample wins over an old row at the same instant. */
    List<Sample> all(UUID userId) {
        TreeMap<Instant, Sample> all = new TreeMap<>();
        jdbc.query(
                        "select at, bpm from hr_sample where user_id = ?",
                        (row, n) -> new Sample(
                                row.getTimestamp("at").toInstant(),
                                sealed.integer(userId, LEGACY_BPM, row.getBytes("bpm"))),
                        userId)
                .forEach(s -> all.put(s.at(), s));
        jdbc.query(
                        "select samples from hr_sample_day where user_id = ? order by date",
                        (row, n) -> HrPack.unpack(sealed.text(userId, SAMPLES, row.getBytes("samples"))),
                        userId)
                .forEach(day -> day.forEach(s -> all.put(s.at(), s)));
        return all.values().stream().sorted(Comparator.comparing(Sample::at)).toList();
    }

    private List<Sample> day(UUID userId, LocalDate date) {
        List<byte[]> found = jdbc.query(
                "select samples from hr_sample_day where user_id = ? and date = ? for update",
                (row, n) -> row.getBytes("samples"),
                userId,
                date);
        return found.isEmpty() ? List.of() : HrPack.unpack(sealed.text(userId, SAMPLES, found.getFirst()));
    }

    private static LocalDate day(Instant at) {
        return LocalDate.ofInstant(at, ZoneOffset.UTC);
    }

    record Sample(Instant at, int bpm) {}
}
