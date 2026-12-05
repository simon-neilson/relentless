package app.relentless.common.cold;

import app.relentless.common.crypto.ColdReader;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Pointers to values in cold storage, and reading them back (D68). A pointer is {@link
 * ColdReader#FORMAT}, the pack's id (16 bytes), the value's offset in it (8) and its length (4).
 * Packs are named by their owner, so a pointer copied to someone else's row finds nothing, and the
 * value it stands for is still bound to its owner by its encryption.
 */
@Configuration
public class ColdValues implements ColdReader {

    private static final Logger log = LoggerFactory.getLogger(ColdValues.class);
    static final int POINTER_BYTES = 1 + 16 + 8 + 4;

    private final ColdStore store;
    private final ExecutorService background = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("cold-forget").factory());

    ColdValues(ColdStore store) {
        this.store = store;
    }

    @Configuration
    static class Stores {

        /**
         * The bucket named by {@code relentless.cold.bucket} (COLD_BUCKET); in memory when {@code
         * relentless.cold.memory} is set; otherwise none, and nothing moves.
         */
        @Bean
        ColdStore coldStore(
                @Value("${relentless.cold.bucket:}") String bucket,
                @Value("${relentless.cold.memory:false}") boolean memory,
                Clock clock) {
            if (memory) {
                return new MemoryColdStore();
            }
            return bucket.isBlank() ? ColdStore.NONE : new GcsColdStore(bucket, clock);
        }
    }

    @Override
    public byte[] fetch(UUID userId, byte[] pointer) {
        if (pointer.length != POINTER_BYTES || pointer[0] != FORMAT) {
            throw new IllegalArgumentException("Not a pointer to cold storage");
        }
        ByteBuffer buffer = ByteBuffer.wrap(pointer, 1, POINTER_BYTES - 1);
        UUID pack = new UUID(buffer.getLong(), buffer.getLong());
        long offset = buffer.getLong();
        int length = buffer.getInt();
        return store.read(objectName(userId, pack), offset, length);
    }

    static byte[] pointer(UUID pack, long offset, int length) {
        return ByteBuffer.allocate(POINTER_BYTES)
                .put(FORMAT)
                .putLong(pack.getMostSignificantBits())
                .putLong(pack.getLeastSignificantBits())
                .putLong(offset)
                .putInt(length)
                .array();
    }

    static UUID packOf(byte[] pointer) {
        ByteBuffer buffer = ByteBuffer.wrap(pointer, 1, 16);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    static String objectName(UUID userId, UUID pack) {
        return prefix(userId) + pack;
    }

    private static String prefix(UUID userId) {
        return "v1/" + userId + "/";
    }

    /**
     * Removes everything a deleted account had in cold storage, once its deletion is committed
     * (FR-DATA-03). Its keys are erased first, so what's there is already unreadable.
     */
    public void forgetAfterCommit(UUID userId) {
        Runnable forget = () -> background.execute(() -> {
            try {
                store.list(prefix(userId)).forEach(store::delete);
            } catch (RuntimeException e) {
                log.warn(
                        "Couldn't remove the cold storage of deleted user {}: {}",
                        userId,
                        e.getClass().getSimpleName());
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    forget.run();
                }
            });
        } else {
            forget.run();
        }
    }
}
