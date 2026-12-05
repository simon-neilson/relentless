package app.relentless.money;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/**
 * A CSV mapping kept for files of the same shape (FR-MON-06), so the next export from the same bank
 * imports with one tap. It holds column numbers and a date layout, nothing from a file.
 */
@Entity
@Table(name = "money_file_mapping")
class MoneyFileMapping extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String signature;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String mapping;

    private @Nullable UUID accountId;

    protected MoneyFileMapping() {}

    MoneyFileMapping(UUID id, UUID userId, String signature, String mapping, @Nullable UUID accountId) {
        super(id);
        this.userId = userId;
        this.signature = signature;
        this.mapping = mapping;
        this.accountId = accountId;
    }

    String getMapping() {
        return mapping;
    }

    @Nullable
    UUID getAccountId() {
        return accountId;
    }

    void update(String mapping, @Nullable UUID accountId) {
        this.mapping = mapping;
        this.accountId = accountId;
    }
}
