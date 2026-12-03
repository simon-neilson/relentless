package app.relentless.settings;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A user's override of one setting, as JSON. Encrypted with the person's key (SPEC FR-KEY-01), except
 * the few that work without their key reads.
 */
@Entity
@Table(name = "setting")
class Setting extends AbstractEntity {

    /**
     * Read without the person's key: by the nightly retention rules (db/retention) and the admin
     * console. Periods and a spend cap, which say nothing of their health. The migration that sealed
     * settings lists the same keys.
     */
    static final Set<String> READABLE = Set.of(
            "ai.monthlyBudgetAud",
            "sync.hrRawRetentionDays",
            "bodyPhotos.purgeAfterDays",
            "conversations.retentionMonths");

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String key;

    /** The value of a {@link #READABLE} setting; null for every other. */
    @JdbcTypeCode(SqlTypes.JSON)
    private String value;

    /** The value of every other setting. */
    @Sealed("setting.sealed_value")
    private String sealedValue;

    protected Setting() {}

    Setting(UUID id, UUID userId, String key, String value) {
        super(id);
        this.userId = userId;
        this.key = key;
        setValue(value);
    }

    String getKey() {
        return key;
    }

    String getValue() {
        return value != null ? value : sealedValue;
    }

    void setValue(String value) {
        if (READABLE.contains(key)) {
            this.value = value;
            this.sealedValue = null;
        } else {
            this.value = null;
            this.sealedValue = value;
        }
    }
}
