package app.relentless.context;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A section as it stood at one version (FR-CTX-04). Written once and never changed. */
@Entity
@Table(name = "context_section_version")
public class ContextSectionVersion extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    @Column(nullable = false)
    private int version;

    @Sealed("context_section_version.title")
    private String title;

    @Sealed("context_section_version.body_md")
    private String bodyMd;

    @Column(nullable = false)
    private boolean bodyEncrypted;

    private LocalDate validFrom;

    private LocalDate validTo;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> taskScope;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SectionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChangedBy changedBy;

    @Column(nullable = false)
    private Instant changedAt;

    protected ContextSectionVersion() {}

    /** A copy of the section as it is now, body as stored (ciphertext for a sensitive section). */
    static ContextSectionVersion of(ContextSection section, ChangedBy changedBy, Instant changedAt) {
        ContextSectionVersion copy = new ContextSectionVersion(UUID.randomUUID());
        copy.userId = section.getUserId();
        copy.sectionId = section.getId();
        copy.version = section.getVersion();
        copy.title = section.getTitle();
        copy.bodyMd = section.getBodyMd();
        copy.bodyEncrypted = section.isBodyEncrypted();
        copy.validFrom = section.getValidFrom();
        copy.validTo = section.getValidTo();
        copy.taskScope = new ArrayList<>(section.getTaskScope());
        copy.status = section.getStatus();
        copy.changedBy = changedBy;
        copy.changedAt = changedAt;
        return copy;
    }

    private ContextSectionVersion(UUID id) {
        super(id);
    }

    public int getVersion() {
        return version;
    }

    public String getTitle() {
        return title;
    }

    public String getBodyMd() {
        return bodyMd;
    }

    public boolean isBodyEncrypted() {
        return bodyEncrypted;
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

    public ChangedBy getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public UUID getSectionId() {
        return sectionId;
    }
}
