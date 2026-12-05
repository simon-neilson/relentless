package app.relentless.context.interview;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

/**
 * One guided interview of one section (FR-INT-02). Its questions, answers and draft are kept as
 * one JSON document, {@link InterviewState}, encrypted when the section is sensitive.
 */
@Entity
@Table(name = "interview")
public class Interview extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InterviewStatus status;

    private String focusItemKey;

    @Sealed("interview.state")
    private String state;

    @Column(nullable = false)
    private boolean stateEncrypted;

    @Version
    @Column(nullable = false)
    private int version;

    protected Interview() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.required("state", state);
    }

    Interview(UUID id, UUID userId, UUID sectionId, String focusItemKey) {
        super(id);
        this.userId = userId;
        this.sectionId = sectionId;
        this.focusItemKey = focusItemKey;
        this.status = InterviewStatus.ACTIVE;
        this.state = "";
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public InterviewStatus getStatus() {
        return status;
    }

    public String getFocusItemKey() {
        return focusItemKey;
    }

    public String getState() {
        return state;
    }

    public boolean isStateEncrypted() {
        return stateEncrypted;
    }

    public int getVersion() {
        return version;
    }

    void setStatus(InterviewStatus status) {
        this.status = status;
    }

    /** @param stored the state as it is stored: ciphertext when {@code encrypted} */
    void setState(String stored, boolean encrypted) {
        this.state = stored;
        this.stateEncrypted = encrypted;
    }
}
