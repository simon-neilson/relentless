package app.relentless.context;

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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One section of a user's context (FR-CTX-01). Sections of the default types are created by
 * {@link ContextSectionRepository#insertIfMissing}; the user's own by the constructor.
 *
 * <p>{@code version} is both the number the user sees and JPA's optimistic lock: Hibernate adds
 * one whenever a change is saved, and refuses a save that started from an older version.
 */
@Entity
@Table(name = "context_section")
public class ContextSection extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String type;

    @Sealed("context_section.title")
    private String title;

    @Sealed("context_section.body_md")
    private String bodyMd;

    private LocalDate validFrom;

    private LocalDate validTo;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> taskScope;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SectionStatus status;

    @Version
    @Column(nullable = false)
    private int version;

    /** True when {@link #bodyMd} holds ciphertext from the field cipher. */
    @Column(nullable = false)
    private boolean bodyEncrypted;

    protected ContextSection() {}

    /** What the database checked before the title was encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("title", title, 1, 80);
        ValueChecks.required("text", bodyMd);
    }

    /** An empty draft of one of the user's own types. */
    ContextSection(UUID id, UUID userId, String type, String title) {
        super(id);
        this.userId = userId;
        this.type = type;
        this.title = title;
        this.bodyMd = "";
        this.taskScope = new ArrayList<>();
        this.status = SectionStatus.DRAFT;
        this.version = 1;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getBodyMd() {
        return bodyMd;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public List<String> getTaskScope() {
        return taskScope;
    }

    public SectionStatus getStatus() {
        return status;
    }

    public int getVersion() {
        return version;
    }

    public boolean isBodyEncrypted() {
        return bodyEncrypted;
    }

    void setTitle(String title) {
        this.title = title;
    }

    /** @param storedBody the text as it is stored: ciphertext when {@code encrypted} */
    void setBody(String storedBody, boolean encrypted) {
        this.bodyMd = storedBody;
        this.bodyEncrypted = encrypted;
    }

    void setValidity(LocalDate from, LocalDate to) {
        this.validFrom = from;
        this.validTo = to;
    }

    void setTaskScope(List<String> taskScope) {
        this.taskScope = new ArrayList<>(taskScope);
    }

    void setStatus(SectionStatus status) {
        this.status = status;
    }
}
