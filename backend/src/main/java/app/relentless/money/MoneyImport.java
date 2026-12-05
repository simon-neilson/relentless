package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/**
 * A bank file being brought in (FR-MON-06). It waits as a draft to review, then is saved as one
 * changeset. The file's name and text are encrypted with the person's key, and the text is cleared
 * once it's saved.
 */
@Entity
@Table(name = "money_import")
class MoneyImport extends AbstractEntity {

    enum Status {
        DRAFT,
        SAVED
    }

    @Column(nullable = false)
    private UUID userId;

    private @Nullable UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MoneyFiles.Format format;

    @Sealed("money_import.file_name")
    private @Nullable String fileName;

    @Sealed("money_import.content")
    private @Nullable String content;

    @JdbcTypeCode(SqlTypes.JSON)
    private @Nullable String mapping;

    private @Nullable String signature;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private int newRecords;

    @Column(nullable = false)
    private int duplicates;

    private @Nullable LocalDate coveredFrom;

    private @Nullable LocalDate coveredTo;

    private @Nullable UUID changesetId;

    private @Nullable Instant savedAt;

    protected MoneyImport() {}

    MoneyImport(
            UUID id,
            UUID userId,
            MoneyFiles.Format format,
            @Nullable String fileName,
            String content,
            @Nullable String signature) {
        super(id);
        this.userId = userId;
        this.format = format;
        this.fileName = fileName;
        this.content = content;
        this.signature = signature;
        this.status = Status.DRAFT;
    }

    UUID getUserId() {
        return userId;
    }

    @Nullable
    UUID getAccountId() {
        return accountId;
    }

    MoneyFiles.Format getFormat() {
        return format;
    }

    @Nullable
    String getFileName() {
        return fileName;
    }

    @Nullable
    String getContent() {
        return content;
    }

    @Nullable
    String getMapping() {
        return mapping;
    }

    @Nullable
    String getSignature() {
        return signature;
    }

    Status getStatus() {
        return status;
    }

    int getNewRecords() {
        return newRecords;
    }

    int getDuplicates() {
        return duplicates;
    }

    @Nullable
    LocalDate getCoveredFrom() {
        return coveredFrom;
    }

    @Nullable
    LocalDate getCoveredTo() {
        return coveredTo;
    }

    @Nullable
    UUID getChangesetId() {
        return changesetId;
    }

    @Nullable
    Instant getSavedAt() {
        return savedAt;
    }

    void setAccountId(@Nullable UUID accountId) {
        this.accountId = accountId;
    }

    void setMapping(@Nullable String mapping) {
        this.mapping = mapping;
    }

    /** Saved: the counts kept, the file's text cleared. */
    void saved(
            int newRecords,
            int duplicates,
            @Nullable LocalDate from,
            @Nullable LocalDate to,
            UUID changesetId,
            Instant at) {
        this.status = Status.SAVED;
        this.newRecords = newRecords;
        this.duplicates = duplicates;
        this.coveredFrom = from;
        this.coveredTo = to;
        this.changesetId = changesetId;
        this.savedAt = at;
        this.content = null;
    }
}
