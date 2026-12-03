package app.relentless.imports;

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
import java.math.BigDecimal;
import java.util.UUID;

/** An uploaded file's parsed rows, its mapping and where the import is up to (FR-BACK-06). */
@Entity
@Table(name = "import_job")
class ImportJob extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // The file and what was read from it are encrypted with the person's key (SPEC FR-KEY-01).
    // What a run would cost and how far it got are usage, not health data, and stay readable.

    @Sealed("import_job.file_name")
    @Column(nullable = false)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportKind kind;

    @Column(nullable = false)
    private String sha256;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportStatus status;

    /** {@code List<SheetInfo>} as JSON. */
    @Sealed("import_job.sheets")
    @Column(nullable = false)
    private String sheets;

    @Sealed("import_job.sheet")
    private String sheet;

    /** {@code Map<String, List<List<String>>>}: each table sheet's rows, as JSON. */
    @Sealed("import_job.rows")
    @Column(nullable = false)
    private String rows;

    /** {@code ImportsApi.ImportMapping} as JSON. */
    @Sealed("import_job.mapping")
    private String mapping;

    @Enumerated(EnumType.STRING)
    private MappingSource mappingSource;

    @Enumerated(EnumType.STRING)
    private ImportMode mode;

    private UUID draftId;
    private UUID conversationId;
    private BigDecimal estimatedCostAud;
    private Long estimatedInputTokens;
    private Long estimatedOutputTokens;
    private Integer estimatedDays;

    @Column(nullable = false)
    private int daysTotal;

    @Column(nullable = false)
    private int daysDone;

    /** {@code Staged} as JSON, while Claude itemises. */
    @Sealed("import_job.staged")
    @Column(nullable = false)
    private String staged;

    /** {@code Notes} as JSON. */
    @Sealed("import_job.notes")
    @Column(nullable = false)
    private String notes;

    @Sealed("import_job.error")
    private String error;

    protected ImportJob() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("file name", fileName, 1, 255);
        ValueChecks.text("error", error, 0, 500);
    }

    ImportJob(
            UUID id,
            UUID userId,
            String fileName,
            ImportKind kind,
            String sha256,
            String sheets,
            String sheet,
            String rows,
            String notes) {
        super(id);
        this.userId = userId;
        this.fileName = fileName;
        this.kind = kind;
        this.sha256 = sha256;
        this.status = ImportStatus.NEEDS_MAPPING;
        this.sheets = sheets;
        this.sheet = sheet;
        this.rows = rows;
        this.staged = "{}";
        this.notes = notes;
    }

    UUID getUserId() {
        return userId;
    }

    String getFileName() {
        return fileName;
    }

    ImportKind getKind() {
        return kind;
    }

    String getSha256() {
        return sha256;
    }

    ImportStatus getStatus() {
        return status;
    }

    void setStatus(ImportStatus status) {
        this.status = status;
    }

    String getSheets() {
        return sheets;
    }

    String getSheet() {
        return sheet;
    }

    void setSheet(String sheet) {
        this.sheet = sheet;
    }

    String getRows() {
        return rows;
    }

    String getMapping() {
        return mapping;
    }

    MappingSource getMappingSource() {
        return mappingSource;
    }

    void setMapping(String mapping, MappingSource source) {
        this.mapping = mapping;
        this.mappingSource = source;
    }

    ImportMode getMode() {
        return mode;
    }

    void setMode(ImportMode mode) {
        this.mode = mode;
    }

    UUID getDraftId() {
        return draftId;
    }

    void setDraftId(UUID draftId) {
        this.draftId = draftId;
    }

    UUID getConversationId() {
        return conversationId;
    }

    void setConversationId(UUID conversationId) {
        this.conversationId = conversationId;
    }

    BigDecimal getEstimatedCostAud() {
        return estimatedCostAud;
    }

    Long getEstimatedInputTokens() {
        return estimatedInputTokens;
    }

    Long getEstimatedOutputTokens() {
        return estimatedOutputTokens;
    }

    Integer getEstimatedDays() {
        return estimatedDays;
    }

    void setEstimate(BigDecimal costAud, Long inputTokens, Long outputTokens, Integer days) {
        this.estimatedCostAud = costAud;
        this.estimatedInputTokens = inputTokens;
        this.estimatedOutputTokens = outputTokens;
        this.estimatedDays = days;
    }

    int getDaysTotal() {
        return daysTotal;
    }

    int getDaysDone() {
        return daysDone;
    }

    void setProgress(int daysTotal, int daysDone) {
        this.daysTotal = daysTotal;
        this.daysDone = daysDone;
    }

    String getStaged() {
        return staged;
    }

    void setStaged(String staged) {
        this.staged = staged;
    }

    String getNotes() {
        return notes;
    }

    void setNotes(String notes) {
        this.notes = notes;
    }

    String getError() {
        return error;
    }

    void setError(String error) {
        this.error = error == null || error.length() <= 500 ? error : error.substring(0, 499) + "…";
    }
}
