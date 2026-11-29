package app.relentless.common.crypto;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A user's data key in its wrapped form: useless without the key that wrapped it. Rows are
 * created by {@link UserDataKeyRepository#insertIfMissing} and never changed.
 */
@Entity
@Table(name = "user_data_key")
class UserDataKey extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private byte[] wrappedKey;

    @Column(nullable = false)
    private String wrappedBy;

    protected UserDataKey() {}

    UUID getUserId() {
        return userId;
    }

    byte[] getWrappedKey() {
        return wrappedKey.clone();
    }

    String getWrappedBy() {
        return wrappedBy;
    }
}
