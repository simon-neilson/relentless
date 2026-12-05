package app.relentless.common.crypto;

import app.relentless.common.db.RowLevelSecurity;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.metamodel.EntityType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Encrypts the health values still stored as plain text (SPEC FR-KEY-01, FR-KEY-14).
 *
 * <p>Columns move to {@code bytea} holding their values marked as not yet encrypted ({@link
 * SealedValues}). Once the operator's switch is on, this encrypts a person's values the first time
 * they use the app after a restart, in the background, and all of them at once before they go
 * Private. At start it also goes through every Standard account, so the values of someone who
 * doesn't come back don't wait for them. It works in Java, a batch at a time, so the database never
 * sees a key.
 */
@Component
public class SealingBackfill {

    private static final Logger log = LoggerFactory.getLogger(SealingBackfill.class);
    private static final int BATCH = 200;
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]*");

    /** Sealed columns that plain SQL writes, with no entity to mark them. */
    private static final List<SealedColumn> WRITTEN_IN_SQL = List.of(
            SealedColumn.of("day_summary.record", "date"),
            SealedColumn.of("goal_milestone.value"),
            SealedColumn.of("goal_plan.start_value", "target_id"),
            SealedColumn.of("hr_sample.bpm", "at"),
            SealedColumn.of("hr_sample_day.samples", "date"),
            SealedColumn.of("working_suggestion.body", "figure"),
            SealedColumn.of("working_suggestion.dismissed", "figure"),
            SealedColumn.of("workout_session_removed.session", "session_id"),
            SealedColumn.of("workout_session_removed.exercises", "session_id"),
            SealedColumn.of("workout_session_removed.sets", "session_id"),
            SealedColumn.of("custom_reminder.name"),
            SealedColumn.of("session_category.name"),
            SealedColumn.of("session_category.icon"),
            SealedColumn.of("session_category.description"),
            SealedColumn.of("session_category.coach_brief"),
            SealedColumn.of("session_category.prompts"),
            SealedColumn.of("session_type.name"),
            SealedColumn.of("session_type.icon"),
            SealedColumn.of("session_type.aliases"),
            SealedColumn.of("session_type.totals"),
            SealedColumn.of("session_type.headline_total"),
            SealedColumn.of("session_type.prompts"),
            SealedColumn.of("session_total.name"),
            SealedColumn.of("session_total.value"),
            SealedColumn.of("session_total.unit"),
            SealedColumn.of("today_layout.cards", "user_id"),
            SealedColumn.of("today_layout.metrics", "user_id"),
            SealedColumn.ofAccount("app_user.dob"),
            SealedColumn.ofAccount("app_user.sex"),
            SealedColumn.ofAccount("app_user.height_cm"));

    /**
     * A sealed column, from its {@link Sealed} name.
     *
     * @param key the column that finds a row: its id, unless the table has none
     * @param owner the column that holds whose row it is: {@code user_id}, or the account's own id
     */
    public record SealedColumn(String table, String column, String key, String owner) {

        static SealedColumn of(String name) {
            return of(name, "id");
        }

        /** A column of the account itself, which is its own owner. */
        static SealedColumn ofAccount(String name) {
            SealedColumn column = of(name, "id");
            return new SealedColumn(column.table(), column.column(), "id", "id");
        }

        static SealedColumn of(String name, String key) {
            String[] parts = name.split("\\.");
            if (parts.length != 2
                    || !NAME.matcher(parts[0]).matches()
                    || !NAME.matcher(parts[1]).matches()
                    || !NAME.matcher(key).matches()) {
                throw new IllegalArgumentException("A sealed column is named table.column: " + name);
            }
            return new SealedColumn(parts[0], parts[1], key, "user_id");
        }

        public String name() {
            return table + "." + column;
        }
    }

    @PersistenceContext
    private EntityManager entityManager;

    private final SealedValues values;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final List<SealedColumn> columns;
    private final boolean sweepOnStart;
    private final Set<UUID> sealed = ConcurrentHashMap.newKeySet();
    private final ExecutorService background = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("sealing-backfill").factory());

    SealingBackfill(
            SealedValues values,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactionManager,
            EntityManagerFactory factory,
            @Value("${relentless.privacy.user-keys.sweep-on-start:true}") boolean sweepOnStart) {
        this.values = values;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = new TransactionTemplate(transactionManager);
        this.columns = columns(factory);
        this.sweepOnStart = sweepOnStart;
    }

    /** Once the server is up, encrypts every Standard account's waiting values in the background. */
    @EventListener(ApplicationReadyEvent.class)
    void sweepSoon() {
        if (values.sealing() && sweepOnStart) {
            background.execute(this::sweep);
        }
    }

    /**
     * Encrypts the waiting values of every account in Standard custody, one after another (FR-KEY-14).
     * Private accounts encrypted everything before they went Private. Returns how many accounts it
     * finished.
     */
    int sweep() {
        @SuppressWarnings("unchecked")
        List<UUID> accounts = transactions.execute(tx -> entityManager
                .createNativeQuery("select * from {h-schema}sealing_standard_accounts()")
                .getResultList());
        int done = 0;
        for (UUID userId : accounts) {
            if (seal(userId)) {
                sealed.add(userId);
                done++;
            }
        }
        log.info("Encrypted the waiting values of {} of {} accounts", done, accounts.size());
        return done;
    }

    @PreDestroy
    void stop() {
        background.shutdownNow();
    }

    /** Every column an entity marks {@link Sealed}, and those plain SQL seals, in name order. */
    public List<SealedColumn> columns() {
        return columns;
    }

    /**
     * Starts encrypting a person's waiting values in the background, once per person while the
     * server runs. Does nothing while the switch is off.
     */
    public void sealSoon(UUID userId) {
        if (!values.sealing() || !sealed.add(userId)) {
            return;
        }
        background.execute(() -> {
            if (!seal(userId)) {
                // Tried again the next time they use the app.
                sealed.remove(userId);
            }
        });
    }

    /** Encrypts a person's waiting values, a batch per transaction. Never logs a value. */
    private boolean seal(UUID userId) {
        try {
            for (SealedColumn column : columns) {
                int done;
                do {
                    done = transactions.execute(tx -> {
                        rowLevelSecurity.bindUser(userId);
                        return sealBatch(userId, column);
                    });
                } while (done == BATCH);
            }
            return true;
        } catch (RuntimeException e) {
            log.warn(
                    "Couldn't encrypt the waiting values of user {}: {}",
                    userId,
                    e.getClass().getSimpleName());
            return false;
        }
    }

    /** Encrypts every waiting value of the user the transaction is bound to, before going Private. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sealAll(UUID userId) {
        for (SealedColumn column : columns) {
            while (sealBatch(userId, column) == BATCH) {
                // Next batch.
            }
        }
        sealed.add(userId);
    }

    private int sealBatch(UUID userId, SealedColumn column) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery(
                        "select " + column.key() + ", " + column.column() + " from {h-schema}" + column.table()
                                + " where " + column.owner() + " = :user and substring(" + column.column()
                                + " from 1 for 1) = decode('00', 'hex') limit " + BATCH)
                .setParameter("user", userId)
                .getResultList();
        for (Object[] row : rows) {
            byte[] waiting = (byte[]) row[1];
            String plain = values.open(userId, column.name(), waiting);
            // Only while it still holds what was read: a value the person changed meanwhile is
            // newer, and already encrypted, so it's left as it is.
            entityManager
                    .createNativeQuery("update {h-schema}" + column.table() + " set " + column.column()
                            + " = :sealed where " + column.key() + " = :key and " + column.owner() + " = :user and "
                            + column.column() + " = :waiting")
                    .setParameter("sealed", values.sealNow(userId, column.name(), plain))
                    .setParameter("key", row[0])
                    .setParameter("user", userId)
                    .setParameter("waiting", waiting)
                    .executeUpdate();
        }
        return rows.size();
    }

    private static List<SealedColumn> columns(EntityManagerFactory factory) {
        List<SealedColumn> found = new ArrayList<>(WRITTEN_IN_SQL);
        for (EntityType<?> entity : factory.getMetamodel().getEntities()) {
            for (Class<?> type = entity.getJavaType();
                    type != null && type != Object.class;
                    type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    Sealed mark = field.getAnnotation(Sealed.class);
                    if (mark != null) {
                        found.add(SealedColumn.of(mark.value()));
                    }
                }
            }
        }
        found.sort(Comparator.comparing(SealedColumn::name));
        return List.copyOf(found);
    }
}
