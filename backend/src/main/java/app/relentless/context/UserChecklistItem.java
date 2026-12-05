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
import java.util.UUID;

/**
 * A checklist item the user added to one of their sections (FR-INT-01). The default items of each
 * section type are configuration, in {@link CoverageTemplates}.
 */
@Entity
@Table(name = "coverage_template")
public class UserChecklistItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    @Column(nullable = false)
    private String itemKey;

    // Encrypted with the person's key (SPEC FR-KEY-01); the item's key is random and stays readable.

    @Sealed("coverage_template.label")
    @Column(nullable = false)
    private String label;

    @Sealed("coverage_template.prompt_hint")
    @Column(nullable = false)
    private String promptHint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Importance importance;

    @Sealed("coverage_template.review_interval_days")
    private Integer reviewIntervalDays;

    protected UserChecklistItem() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("label", label, 1, 120);
        ValueChecks.text("hint", promptHint, 0, 300);
        ValueChecks.between("review interval", reviewIntervalDays, 1, 3650);
    }

    UserChecklistItem(
            UUID id,
            UUID userId,
            UUID sectionId,
            String itemKey,
            String label,
            String promptHint,
            Importance importance,
            Integer reviewIntervalDays) {
        super(id);
        this.userId = userId;
        this.sectionId = sectionId;
        this.itemKey = itemKey;
        this.label = label;
        this.promptHint = promptHint;
        this.importance = importance;
        this.reviewIntervalDays = reviewIntervalDays;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public String getItemKey() {
        return itemKey;
    }

    ChecklistItem toItem() {
        return new ChecklistItem(itemKey, label, promptHint, importance, reviewIntervalDays, true);
    }
}
