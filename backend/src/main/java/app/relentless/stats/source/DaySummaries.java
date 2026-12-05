package app.relentless.stats.source;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.sessions.SessionRegistryService;
import app.relentless.settings.SettingsService;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each day's figures, kept in {@code day_summary} so the engine reads one small row per day rather
 * than every entry since the account began. A row is sealed with the person's data key (FR-KEY-01),
 * as the entries are.
 *
 * <p>The database keeps the rows honest: a trigger on every table a day's figures come from marks
 * the day as changed whatever wrote it (V202612052330__day_summary.sql), and a row is used only when
 * it was worked out by this {@link #VERSION} of the code, under the person's current session types
 * and active-burn source. Every other day in a range is summed from its entries here, as before, and
 * written back once the reading transaction has committed, unless the day changed meanwhile.
 *
 * <p>Nothing is kept for a manager's read (FR-SHR-07): it sees only what's shared, and may write
 * nothing of the person's.
 */
@Component
class DaySummaries {

    /**
     * How a day's figures are summed and stored. Change it whenever anything that decides a {@link
     * DayContent} changes, such as {@link EntryTables#contents}, {@link DaySummaryCodec}, or the rules
     * they call on, and every kept day is summed again on its next read. {@code
     * DaySummariesVersionTest} checks that a change to those files comes with a new version.
     */
    static final int VERSION = 1;

    static final String FIELD = "day_summary.record";

    /** The setting that picks the active burn (FR-HIST-04): a day's figures depend on it. */
    static final String KCAL_SOURCE = "activity.activeKcalSource";

    /** Days kept fresh this close together are summed with the stale days around them, in one read. */
    private static final int GAP = 7;

    private static final byte[] NOTHING = new byte[0];

    private static final Logger log = LoggerFactory.getLogger(DaySummaries.class);

    /** Sums a range of days from their entries. */
    @FunctionalInterface
    interface Entries {
        Map<LocalDate, DayContent> contents(UUID userId, LocalDate from, LocalDate to);
    }

    private final EntityManager entityManager;
    private final SealedValues sealed;
    private final RowLevelSecurity rowLevelSecurity;
    private final SettingsService settings;
    private final SessionRegistryService registries;
    private final TransactionTemplate writes;
    private final boolean enabled;

    DaySummaries(
            EntityManager entityManager,
            SealedValues sealed,
            RowLevelSecurity rowLevelSecurity,
            SettingsService settings,
            SessionRegistryService registries,
            PlatformTransactionManager transactionManager,
            @Value("${relentless.stats.day-summaries:true}") boolean enabled) {
        this.entityManager = entityManager;
        this.sealed = sealed;
        this.rowLevelSecurity = rowLevelSecurity;
        this.settings = settings;
        this.registries = registries;
        this.writes = new TransactionTemplate(transactionManager);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.enabled = enabled;
    }

    /**
     * The figures of each day in a range that has any, from the kept rows where they're current and
     * from the entries for the rest. The same as {@code entries.contents(userId, from, to)}.
     */
    Map<LocalDate, DayContent> contents(UUID userId, LocalDate from, LocalDate to, Entries entries) {
        if (!enabled || rowLevelSecurity.boundToShare()) {
            return entries.contents(userId, from, to);
        }
        String basis = basis(userId);
        Map<LocalDate, Kept> kept = read(userId, from, to);
        Map<LocalDate, DayContent> result = new TreeMap<>();
        List<LocalDate> stale = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            Kept row = kept.get(date);
            Optional<Optional<DayContent>> fresh = row == null ? Optional.empty() : open(userId, date, row, basis);
            if (fresh.isPresent()) {
                fresh.get().ifPresent(content -> result.put(row.date(), content));
            } else {
                stale.add(date);
            }
        }
        if (stale.isEmpty()) {
            return result;
        }
        Map<LocalDate, DayContent> summed = new TreeMap<>();
        for (LocalDate[] range : ranges(stale)) {
            summed.putAll(entries.contents(userId, range[0], range[1]));
        }
        List<Write> toWrite = new ArrayList<>();
        for (LocalDate date : stale) {
            DayContent content = summed.get(date);
            if (content != null) {
                result.put(date, content);
            }
            Kept row = kept.get(date);
            toWrite.add(new Write(date, row == null ? null : row.stamp(), content));
        }
        writeAfterCommit(userId, basis, toWrite);
        return result;
    }

    /**
     * What a day's figures were worked out under besides the entries: the person's session types and
     * active-burn source. Hashed, and kept only inside the sealed value.
     */
    String basis(UUID userId) {
        String text = settings.value(userId, KCAL_SOURCE).asString()
                + '\n'
                + registries.registry(userId).resolvingText();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Kept(LocalDate date, long stamp, byte[] record) {}

    /**
     * A day's row to write: its stamp when it was read (null when it had none), and its figures (null
     * when it has none).
     */
    private record Write(LocalDate date, Long stamp, DayContent content) {}

    private Map<LocalDate, Kept> read(UUID userId, LocalDate from, LocalDate to) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery("""
                        select date, stamp, case when version = :version then record end
                        from {h-schema}day_summary
                        where user_id = :user and date between :from and :to
                        """)
                .setParameter("version", VERSION)
                .setParameter("user", userId)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        Map<LocalDate, Kept> kept = new TreeMap<>();
        for (Object[] row : rows) {
            LocalDate date = row[0] instanceof Date d ? d.toLocalDate() : (LocalDate) row[0];
            kept.put(date, new Kept(date, ((Number) row[1]).longValue(), (byte[]) row[2]));
        }
        return kept;
    }

    /**
     * A kept day's figures, if they're current: present and empty for a day with nothing on it; not
     * present when the day changed, was kept by another version or basis, or can't be read.
     */
    private Optional<Optional<DayContent>> open(UUID userId, LocalDate date, Kept row, String basis) {
        if (row.record() == null) {
            return Optional.empty();
        }
        if (row.record().length == 0) {
            return Optional.of(Optional.empty());
        }
        return DaySummaryCodec.read(sealed.open(userId, FIELD, row.record()), date, basis)
                .map(Optional::of);
    }

    private byte[] seal(UUID userId, LocalDate date, String basis, DayContent content) {
        return content == null ? NOTHING : sealed.seal(userId, FIELD, DaySummaryCodec.write(date, basis, content));
    }

    /** The stale days as ranges to sum, joining those a few fresh days apart. */
    static List<LocalDate[]> ranges(List<LocalDate> stale) {
        List<LocalDate[]> ranges = new ArrayList<>();
        for (LocalDate date : stale) {
            LocalDate[] last = ranges.isEmpty() ? null : ranges.getLast();
            if (last != null && !date.isAfter(last[1].plusDays(GAP))) {
                last[1] = date;
            } else {
                ranges.add(new LocalDate[] {date, date});
            }
        }
        return ranges;
    }

    /**
     * Keeps the days summed here once the reading transaction commits, in a transaction of its own. A
     * day whose stamp moved since it was read changed meanwhile, so it's left for the next read. A
     * read that rolls back keeps nothing.
     */
    private void writeAfterCommit(UUID userId, String basis, List<Write> toWrite) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                write(userId, basis, toWrite);
            }
        });
    }

    /** Sealed here rather than while reading: sealing may need to write the person's key first. */
    private void write(UUID userId, String basis, List<Write> toWrite) {
        try {
            writes.executeWithoutResult(tx -> {
                rowLevelSecurity.bindUser(userId);
                entityManager.unwrap(Session.class).doWork(connection -> {
                    try (PreparedStatement insert = connection.prepareStatement("""
                                    insert into day_summary (user_id, date, version, stamp, record)
                                    values (?, ?, ?, 0, ?)
                                    on conflict (user_id, date) do nothing
                                    """);
                            PreparedStatement update = connection.prepareStatement("""
                                    update day_summary set version = ?, record = ?, updated_at = now()
                                    where user_id = ? and date = ? and stamp = ?
                                    """)) {
                        for (Write w : toWrite) {
                            if (w.stamp() == null) {
                                insert.setObject(1, userId);
                                insert.setObject(2, w.date());
                                insert.setInt(3, VERSION);
                                insert.setBytes(4, seal(userId, w.date(), basis, w.content()));
                                insert.addBatch();
                            } else {
                                update.setInt(1, VERSION);
                                update.setBytes(2, seal(userId, w.date(), basis, w.content()));
                                update.setObject(3, userId);
                                update.setObject(4, w.date());
                                update.setLong(5, w.stamp());
                                update.addBatch();
                            }
                        }
                        insert.executeBatch();
                        update.executeBatch();
                    }
                });
            });
        } catch (RuntimeException e) {
            // The days are summed from their entries again next time. Never logs a value.
            log.warn(
                    "Couldn't keep the day summaries of user {}: {}",
                    userId,
                    e.getClass().getSimpleName());
        }
    }
}
