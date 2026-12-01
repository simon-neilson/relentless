package app.relentless.bodyphoto;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hands memory that native code has freed back to the system. The pose model (ONNX Runtime) and the
 * JPEG and PNG codecs allocate outside the Java heap, and glibc keeps what they free for reuse
 * rather than returning it. On a 1 GiB server that kept memory, added to the heap, got the instance
 * killed during a batch of gallery photos (1 Dec 2026). {@code malloc_trim} gives it back.
 *
 * <p>Only glibc has {@code malloc_trim}: elsewhere (a Mac running tests) this does nothing.
 */
final class NativeHeap {

    private static final Logger log = LoggerFactory.getLogger(NativeHeap.class);

    private static final Optional<MethodHandle> MALLOC_TRIM = find();

    private NativeHeap() {}

    /** Returns freed native memory to the system, where the platform allows it. */
    static void trim() {
        MALLOC_TRIM.ifPresent(trim -> {
            try {
                trim.invoke(0L);
            } catch (Throwable e) {
                log.warn("Couldn't trim the native heap: {}", e.getClass().getSimpleName());
            }
        });
    }

    private static Optional<MethodHandle> find() {
        try {
            Linker linker = Linker.nativeLinker();
            return linker.defaultLookup()
                    .find("malloc_trim")
                    .map(address -> linker.downcallHandle(
                            address, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG)));
        } catch (RuntimeException e) {
            log.info(
                    "No malloc_trim here, so native memory isn't trimmed: {}",
                    e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
