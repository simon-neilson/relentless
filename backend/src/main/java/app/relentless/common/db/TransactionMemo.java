package app.relentless.common.db;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Remembers what a read-only transaction has already read, so a request that works out the same
 * figures several times (a goal's progress, then its metric's state, then its label) reads the
 * rows once. Every row the database sends is paid for in network transfer.
 *
 * <p>Only inside a read-only transaction, where nothing the transaction does can change what it
 * read; anywhere else it loads every time. Forgotten when the transaction ends.
 */
public final class TransactionMemo {

    private static final Object RESOURCE = new Object();

    private TransactionMemo() {}

    /** The value remembered for this key in the current read-only transaction, or loaded now. */
    public static <T> T get(Object key, Supplier<T> load) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
                || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            return load.get();
        }
        Map<Object, Object> memo = memo();
        if (memo.containsKey(key)) {
            @SuppressWarnings("unchecked")
            T known = (T) memo.get(key);
            return known;
        }
        // Not computeIfAbsent: loading can read through here again, for another key.
        T loaded = load.get();
        memo.put(key, loaded);
        return loaded;
    }

    /**
     * Like {@link #get}, but in any transaction, read-only or not. Only for values whose every write
     * calls {@link #forget} with the same key, so a transaction that changes them reads them again.
     */
    public static <T> T getUntilChanged(Object key, Supplier<T> load) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return load.get();
        }
        Map<Object, Object> memo = memo();
        if (memo.containsKey(key)) {
            @SuppressWarnings("unchecked")
            T known = (T) memo.get(key);
            return known;
        }
        T loaded = load.get();
        memo.put(key, loaded);
        return loaded;
    }

    /** What changes the value kept for this key: the next read loads it again. */
    public static void forget(Object key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            @SuppressWarnings("unchecked")
            Map<Object, Object> memo = (Map<Object, Object>) TransactionSynchronizationManager.getResource(RESOURCE);
            if (memo != null) {
                memo.remove(key);
            }
        }
    }

    private static Map<Object, Object> memo() {
        @SuppressWarnings("unchecked")
        Map<Object, Object> memo = (Map<Object, Object>) TransactionSynchronizationManager.getResource(RESOURCE);
        if (memo == null) {
            Map<Object, Object> fresh = new HashMap<>();
            TransactionSynchronizationManager.bindResource(RESOURCE, fresh);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(RESOURCE);
                }
            });
            memo = fresh;
        }
        return memo;
    }
}
