package app.relentless.common.cold;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoUsers;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Moves large sealed values past their age to cold storage, once a day (SPEC §9.5, D68): coach
 * transcripts, chat messages and body photos after 90 days; history revisions and a night's sleep
 * stages after a year. Values go as they are, encrypted with the person's own key, in one pack per
 * person, column and run, and each row keeps a pointer, so reading them needs no change. A value
 * not yet encrypted stays where it is, and so do demo accounts, which are copied whole.
 *
 * <p>Each day one server instance starts the move, for every account in turn. It also clears up
 * packs nothing points to any more, some weeks after the last pointer went, so a restored backup
 * still finds them. Never logs a value.
 */
@Component
public class ColdMover {

    private static final Logger log = LoggerFactory.getLogger(ColdMover.class);

    /** A column whose values move once their row hasn't changed for {@code days}. */
    record Source(String table, String column, int days) {

        String name() {
            return table + "." + column;
        }
    }

    static final List<Source> SOURCES = List.of(
            new Source("coach_output", "transcript", 90),
            new Source("conversation_message", "content", 90),
            new Source("body_photo", "image", 90),
            new Source("entity_revision", "before", 365),
            new Source("entity_revision", "after", 365),
            new Source("sleep_session", "stages", 365));

    /** Smaller values stay: a pointer and a pack entry would save little. */
    static final int MIN_BYTES = 256;

    private static final int BATCH = 500;
    private static final int PACK_BYTES = 8 * 1024 * 1024;

    /** How long a pack nothing points to is kept: longer than any backup (§9.5). */
    static final Duration KEEP_UNREFERENCED = Duration.ofDays(35);

    @PersistenceContext
    private EntityManager entityManager;

    private final ColdStore store;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final DemoUsers demoUsers;
    private final Clock clock;
    private final boolean sweepOnStart;
    private final ScheduledExecutorService background = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("cold-mover").factory());

    ColdMover(
            ColdStore store,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            DemoUsers demoUsers,
            Clock clock,
            @Value("${relentless.cold.sweep-on-start:true}") boolean sweepOnStart) {
        this.store = store;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = new TransactionTemplate(transactionManager);
        this.demoUsers = demoUsers;
        this.clock = clock;
        this.sweepOnStart = sweepOnStart;
    }

    /** From start, looks every hour for a day whose move hasn't started. */
    @EventListener(ApplicationReadyEvent.class)
    void startSoon() {
        if (sweepOnStart && store != ColdStore.NONE) {
            background.scheduleWithFixedDelay(this::runIfDue, 1, 60, TimeUnit.MINUTES);
        }
    }

    @PreDestroy
    void stop() {
        background.shutdownNow();
    }

    /** Runs today's move, unless another instance has started it. */
    void runIfDue() {
        try {
            if (!store.ready()) {
                return;
            }
            Integer claimed = transactions.execute(tx -> entityManager
                    .createNativeQuery("insert into {h-schema}cold_sweep_day (day) values (current_date)"
                            + " on conflict do nothing")
                    .executeUpdate());
            if (claimed != null && claimed == 1) {
                runAll();
            }
        } catch (RuntimeException e) {
            log.warn("The move to cold storage stopped: {}", e.getClass().getSimpleName());
        }
    }

    /** Every account in turn. Returns how many values moved. */
    int runAll() {
        @SuppressWarnings("unchecked")
        List<UUID> accounts = transactions.execute(tx -> entityManager
                .createNativeQuery("select * from {h-schema}cold_accounts()")
                .getResultList());
        int moved = 0;
        for (UUID userId : accounts == null ? List.<UUID>of() : accounts) {
            try {
                moved += run(userId);
            } catch (RuntimeException e) {
                log.warn(
                        "Couldn't move the old values of user {} to cold storage: {}",
                        userId,
                        e.getClass().getSimpleName());
            }
        }
        log.info("Moved {} values of {} accounts to cold storage", moved, accounts == null ? 0 : accounts.size());
        return moved;
    }

    /** Moves one account's values that are due, then clears up its packs. Returns how many moved. */
    int run(UUID userId) {
        if (demoUsers.isDemo(userId)) {
            return 0;
        }
        int moved = 0;
        for (Source source : SOURCES) {
            int done;
            do {
                done = moveBatch(userId, source);
                moved += done;
            } while (done > 0);
        }
        clearUp(userId);
        return moved;
    }

    private int moveBatch(UUID userId, Source source) {
        Instant before = clock.instant().minus(Duration.ofDays(source.days()));
        List<Object[]> rows = bound(userId, () -> {
            @SuppressWarnings("unchecked")
            List<Object[]> found = entityManager
                    .createNativeQuery("select id, " + source.column() + " from {h-schema}" + source.table()
                            + " where user_id = :user and updated_at < :before and octet_length(" + source.column()
                            + ") >= " + MIN_BYTES + " and substring(" + source.column() + " from 1 for 1) in"
                            + " (decode('01', 'hex'), decode('02', 'hex')) order by updated_at, id limit " + BATCH)
                    .setParameter("user", userId)
                    .setParameter("before", before)
                    .getResultList();
            return found;
        });
        if (rows.isEmpty()) {
            return 0;
        }
        UUID pack = UUID.randomUUID();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        List<Object[]> packed = new ArrayList<>();
        List<byte[]> pointers = new ArrayList<>();
        for (Object[] row : rows) {
            byte[] value = (byte[]) row[1];
            if (!packed.isEmpty() && bytes.size() + value.length > PACK_BYTES) {
                break;
            }
            pointers.add(ColdValues.pointer(pack, bytes.size(), value.length));
            bytes.writeBytes(value);
            packed.add(row);
        }
        // Recorded first, so a pack stored but never pointed to is still cleared up.
        bound(
                userId,
                () -> entityManager
                        .createNativeQuery("insert into {h-schema}cold_pack (id, user_id, source, bytes, value_count)"
                                + " values (:id, :user, :source, :bytes, :count)")
                        .setParameter("id", pack)
                        .setParameter("user", userId)
                        .setParameter("source", source.name())
                        .setParameter("bytes", bytes.size())
                        .setParameter("count", packed.size())
                        .executeUpdate());
        store.put(ColdValues.objectName(userId, pack), bytes.toByteArray());
        return bound(userId, () -> {
            int moved = 0;
            for (int i = 0; i < packed.size(); i++) {
                // Only while it still holds what was packed: a value changed meanwhile stays.
                moved += entityManager
                        .createNativeQuery("update {h-schema}" + source.table() + " set " + source.column()
                                + " = :pointer where id = :id and user_id = :user and " + source.column()
                                + " = :packed")
                        .setParameter("pointer", pointers.get(i))
                        .setParameter("id", packed.get(i)[0])
                        .setParameter("user", userId)
                        .setParameter("packed", packed.get(i)[1])
                        .executeUpdate();
            }
            return moved;
        });
    }

    /**
     * Marks the packs nothing points to any more, and removes those marked longer than {@link
     * #KEEP_UNREFERENCED}. A pack gets a day before it's looked at, for its pointers to be written.
     */
    void clearUp(UUID userId) {
        Instant now = clock.instant();
        List<UUID> gone = bound(userId, () -> {
            @SuppressWarnings("unchecked")
            List<Object[]> packs = entityManager
                    .createNativeQuery("select id, source, unreferenced_at from {h-schema}cold_pack"
                            + " where user_id = :user and created_at < :settled")
                    .setParameter("user", userId)
                    .setParameter("settled", now.minus(Duration.ofDays(1)))
                    .getResultList();
            if (packs.isEmpty()) {
                return List.of();
            }
            Set<UUID> live = new HashSet<>();
            for (Source source : SOURCES) {
                @SuppressWarnings("unchecked")
                List<byte[]> pointers = entityManager
                        .createNativeQuery("select " + source.column() + " from {h-schema}" + source.table()
                                + " where user_id = :user and substring(" + source.column()
                                + " from 1 for 1) = decode('03', 'hex')")
                        .setParameter("user", userId)
                        .getResultList();
                pointers.forEach(pointer -> live.add(ColdValues.packOf(pointer)));
            }
            List<UUID> remove = new ArrayList<>();
            for (Object[] pack : packs) {
                UUID id = (UUID) pack[0];
                Instant unreferenced = instant(pack[2]);
                if (live.contains(id)) {
                    if (unreferenced != null) {
                        mark(id, null);
                    }
                } else if (unreferenced == null) {
                    mark(id, now);
                } else if (unreferenced.isBefore(now.minus(KEEP_UNREFERENCED))) {
                    remove.add(id);
                }
            }
            return remove;
        });
        for (UUID pack : gone) {
            store.delete(ColdValues.objectName(userId, pack));
            bound(
                    userId,
                    () -> entityManager
                            .createNativeQuery("delete from {h-schema}cold_pack where id = :id and user_id = :user")
                            .setParameter("id", pack)
                            .setParameter("user", userId)
                            .executeUpdate());
        }
    }

    private void mark(UUID pack, Instant at) {
        var update = entityManager.createNativeQuery("update {h-schema}cold_pack set unreferenced_at = "
                + (at == null ? "null" : ":at") + " where id = :id");
        if (at != null) {
            update.setParameter("at", java.time.OffsetDateTime.ofInstant(at, java.time.ZoneOffset.UTC));
        }
        update.setParameter("id", pack).executeUpdate();
    }

    private static Instant instant(Object value) {
        return switch (value) {
            case null -> null;
            case Instant instant -> instant;
            case java.time.OffsetDateTime time -> time.toInstant();
            case java.sql.Timestamp time -> time.toInstant();
            default ->
                throw new IllegalStateException(
                        "Not a time: " + value.getClass().getSimpleName());
        };
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(tx -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
