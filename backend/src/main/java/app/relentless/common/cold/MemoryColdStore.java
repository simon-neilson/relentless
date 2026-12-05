package app.relentless.common.cold;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;

/** Cold storage in memory, for tests and running locally. */
public class MemoryColdStore implements ColdStore {

    private final Map<String, byte[]> objects = new ConcurrentSkipListMap<>();

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public void put(String name, byte[] bytes) {
        if (objects.putIfAbsent(name, bytes.clone()) != null) {
            throw new IllegalStateException("Already stored: " + name);
        }
    }

    @Override
    public byte[] read(String name, long offset, int length) {
        byte[] object = objects.get(name);
        if (object == null || offset < 0 || offset + length > object.length) {
            throw new IllegalStateException("Not in cold storage: " + name);
        }
        return Arrays.copyOfRange(object, (int) offset, (int) offset + length);
    }

    @Override
    public void delete(String name) {
        objects.remove(name);
    }

    @Override
    public List<String> list(String prefix) {
        return objects.keySet().stream().filter(name -> name.startsWith(prefix)).toList();
    }
}
