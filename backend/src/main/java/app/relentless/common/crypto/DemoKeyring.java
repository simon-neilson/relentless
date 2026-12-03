package app.relentless.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The one data key every demo account uses (SPEC FR-ACC-12), in place of a key of its own.
 *
 * <p>A demo account holds only made-up data, and is copied row by row when it's saved as a new
 * demo, reset or moved forward to today. A value sealed with an account's own key is bound to that
 * account and wouldn't open in the copy, so demo accounts share this key and bind their values to
 * "demo" instead. It's wrapped like any data key (Cloud KMS in production) and kept unwrapped in
 * memory once read.
 */
@Component
class DemoKeyring implements SmartInitializingSingleton {

    /** What the shared key's values are bound to, in place of an account's id. */
    static final String OWNER = "demo";

    private static final byte[] CONTEXT = "relentless-demo-keyring".getBytes(StandardCharsets.UTF_8);
    private static final int KEY_BYTES = 32;

    private final JdbcTemplate jdbc;
    private final ObjectProvider<KeyWrapper> wrapper;
    private final SecureRandom random = new SecureRandom();
    private volatile SecretKey key;

    DemoKeyring(JdbcTemplate jdbc, ObjectProvider<KeyWrapper> wrapper) {
        this.jdbc = jdbc;
        this.wrapper = wrapper;
    }

    /**
     * Makes the key the first time the server starts, before it takes any request, so reading it
     * never writes.
     */
    @Override
    public void afterSingletonsInstantiated() {
        if (stored().isEmpty()) {
            KeyWrapper keyWrapper = wrapper.getObject();
            byte[] fresh = new byte[KEY_BYTES];
            random.nextBytes(fresh);
            jdbc.update(
                    "insert into app.demo_keyring (id, wrapped_key, wrapped_by) values (1, ?, ?) on conflict do nothing",
                    keyWrapper.wrap(fresh, CONTEXT),
                    keyWrapper.id());
            Arrays.fill(fresh, (byte) 0);
        }
    }

    SecretKey key() {
        SecretKey current = key;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (key == null) {
                key = load();
            }
            return key;
        }
    }

    private SecretKey load() {
        List<byte[]> stored = stored();
        if (stored.isEmpty()) {
            throw new IllegalStateException("The demo key is made when the server starts, and it isn't there");
        }
        byte[] raw = wrapper.getObject().unwrap(stored.getFirst(), CONTEXT);
        SecretKey unwrapped = new SecretKeySpec(raw, "AES");
        Arrays.fill(raw, (byte) 0);
        return unwrapped;
    }

    private List<byte[]> stored() {
        return jdbc.query("select wrapped_key from app.demo_keyring where id = 1", (rs, n) -> rs.getBytes(1));
    }
}
