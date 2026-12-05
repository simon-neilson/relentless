package app.relentless.library;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import app.relentless.logging.MealSlot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Foods eaten together, such as a usual breakfast (FR-FOOD-05). */
@Entity
@Table(name = "meal_template")
class MealTemplate extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("meal_template.name")
    @Column(nullable = false)
    private String name;

    /** {@code LibraryApi.MealItem} list, as JSON. */
    @Sealed("meal_template.items")
    @Column(nullable = false)
    private String items;

    @Enumerated(EnumType.STRING)
    private MealSlot mealSlot;

    @Sealed("meal_template.use_count")
    @Column(nullable = false)
    private Integer useCount = 0;

    private Instant lastUsedAt;
    private Instant archivedAt;

    /**
     * Raised by every change a person makes to it, and by archiving, never by logging it (FR-SYNC-02):
     * a change from an older copy is refused (FR-SYNC-05).
     */
    @Column(nullable = false)
    private long version;

    protected MealTemplate() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 120);
        ValueChecks.required("items", items);
        ValueChecks.atLeast("use count", useCount, 0);
    }

    MealTemplate(UUID id, UUID userId, String name, String items, MealSlot mealSlot) {
        super(id);
        this.userId = userId;
        set(name, items, mealSlot);
    }

    void set(String name, String items, MealSlot mealSlot) {
        version++;
        this.name = name.strip();
        this.items = items;
        this.mealSlot = mealSlot;
    }

    void used(Instant at) {
        useCount++;
        lastUsedAt = at;
    }

    String getName() {
        return name;
    }

    String getItems() {
        return items;
    }

    MealSlot getMealSlot() {
        return mealSlot;
    }

    int getUseCount() {
        return useCount;
    }

    Instant getLastUsedAt() {
        return lastUsedAt;
    }

    Instant getArchivedAt() {
        return archivedAt;
    }

    long getVersion() {
        return version;
    }

    void setArchivedAt(Instant archivedAt) {
        version++;
        this.archivedAt = archivedAt;
    }
}
