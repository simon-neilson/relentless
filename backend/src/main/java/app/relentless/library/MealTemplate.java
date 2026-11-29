package app.relentless.library;

import app.relentless.common.persistence.AbstractEntity;
import app.relentless.logging.MealSlot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Foods eaten together, such as a usual breakfast (FR-FOOD-05). */
@Entity
@Table(name = "meal_template")
class MealTemplate extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String name;

    /** {@code LibraryApi.MealItem} list, as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String items;

    @Enumerated(EnumType.STRING)
    private MealSlot mealSlot;

    @Column(nullable = false)
    private int useCount;

    private Instant lastUsedAt;
    private Instant archivedAt;

    protected MealTemplate() {}

    MealTemplate(UUID id, UUID userId, String name, String items, MealSlot mealSlot) {
        super(id);
        this.userId = userId;
        set(name, items, mealSlot);
    }

    void set(String name, String items, MealSlot mealSlot) {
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

    void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }
}
