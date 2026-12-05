package app.relentless.common.cold;

import java.util.List;

/**
 * Where sealed values go once they're old (D68): a Cloud Storage bucket in production. Objects are
 * packs of values that are still encrypted with each person's own data key, so the store never
 * holds anything it could read.
 */
public interface ColdStore {

    /** Whether values can be moved here now. Reading is tried either way. */
    boolean ready();

    /** Stores a new object; one that's already there is never overwritten. */
    void put(String name, byte[] bytes);

    /** Part of an object. */
    byte[] read(String name, long offset, int length);

    /** Removes an object; one that's already gone is fine. */
    void delete(String name);

    /** The names of the objects that start with a prefix. */
    List<String> list(String prefix);

    /** No store: nothing moves, and a pointer can't be read. */
    ColdStore NONE = new ColdStore() {
        @Override
        public boolean ready() {
            return false;
        }

        @Override
        public void put(String name, byte[] bytes) {
            throw new IllegalStateException("No cold storage is set up");
        }

        @Override
        public byte[] read(String name, long offset, int length) {
            throw new IllegalStateException("No cold storage is set up");
        }

        @Override
        public void delete(String name) {
            // Nothing stored.
        }

        @Override
        public List<String> list(String prefix) {
            return List.of();
        }
    };
}
