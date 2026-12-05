package app.relentless.logging;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** A food or drink item eaten on a day (FR-FOOD-01 to FR-FOOD-07). */
@Entity
@Table(name = "food_entry")
class FoodEntry extends AbstractEntity {

    /**
     * Raised by the database on every change (FR-SYNC-02), and read back after each write, so a change
     * made from an older copy can be refused (FR-SYNC-05). The history doesn't keep it.
     */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(insertable = false, updatable = false)
    private long version;

    /** Everything about the entry that the history keeps (FR-HIST-01). */
    record State(
            LocalDate occurredOn,
            Instant occurredAt,
            MealSlot mealSlot,
            String description,
            BigDecimal quantity,
            String unit,
            BigDecimal kcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal sugarG,
            BigDecimal fibreG,
            BigDecimal alcoholStd,
            UUID foodItemId,
            EntrySource source,
            Provenance provenance,
            BigDecimal confidence,
            List<String> assumptions,
            UUID conversationId,
            Instant deletedAt) {

        State {
            quantity = Numbers.scale(quantity, 2);
            kcal = Numbers.scale(kcal, 1);
            proteinG = Numbers.scale(proteinG, 1);
            carbsG = Numbers.scale(carbsG, 1);
            fatG = Numbers.scale(fatG, 1);
            sugarG = Numbers.scale(sugarG, 1);
            fibreG = Numbers.scale(fibreG, 1);
            alcoholStd = Numbers.scale(alcoholStd, 2);
            confidence = Numbers.scale(confidence, 2);
            assumptions = assumptions == null ? List.of() : List.copyOf(assumptions);
            ValueChecks.text("description", description, 1, EntriesApi.MAX_DESCRIPTION);
            ValueChecks.text("unit", unit, 0, 30);
            ValueChecks.atLeast("kcal", ValueChecks.required("kcal", kcal), 0);
            ValueChecks.above("quantity", quantity, 0);
            ValueChecks.atLeast("protein", proteinG, 0);
            ValueChecks.atLeast("carbs", carbsG, 0);
            ValueChecks.atLeast("fat", fatG, 0);
            ValueChecks.atLeast("sugar", sugarG, 0);
            ValueChecks.atLeast("fibre", fibreG, 0);
            ValueChecks.atLeast("alcohol", alcoholStd, 0);
            ValueChecks.between("confidence", ValueChecks.required("confidence", confidence), 0, 1);
        }
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MealSlot mealSlot;

    // What and how much are health values, encrypted with the person's key (FR-KEY-01). The
    // database can't check them any more, so State does.

    @Sealed("food_entry.description")
    @Column(nullable = false)
    private String description;

    @Sealed("food_entry.quantity")
    private BigDecimal quantity;

    @Sealed("food_entry.unit")
    private String unit;

    @Sealed("food_entry.kcal")
    @Column(nullable = false)
    private BigDecimal kcal;

    @Sealed("food_entry.protein_g")
    @Column(name = "protein_g")
    private BigDecimal proteinG;

    @Sealed("food_entry.carbs_g")
    @Column(name = "carbs_g")
    private BigDecimal carbsG;

    @Sealed("food_entry.fat_g")
    @Column(name = "fat_g")
    private BigDecimal fatG;

    @Sealed("food_entry.sugar_g")
    @Column(name = "sugar_g")
    private BigDecimal sugarG;

    @Sealed("food_entry.fibre_g")
    @Column(name = "fibre_g")
    private BigDecimal fibreG;

    @Sealed("food_entry.alcohol_std")
    private BigDecimal alcoholStd;

    private UUID foodItemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntrySource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Sealed("food_entry.confidence")
    @Column(nullable = false)
    private BigDecimal confidence;

    @Sealed("food_entry.assumptions")
    @Column(nullable = false)
    private List<String> assumptions;

    private UUID conversationId;
    private Instant deletedAt;

    protected FoodEntry() {}

    FoodEntry(UUID id, UUID userId, State state) {
        super(id);
        this.userId = userId;
        apply(state);
    }

    State state() {
        return new State(
                occurredOn,
                occurredAt,
                mealSlot,
                description,
                quantity,
                unit,
                kcal,
                proteinG,
                carbsG,
                fatG,
                sugarG,
                fibreG,
                alcoholStd,
                foodItemId,
                source,
                provenance,
                confidence,
                assumptions,
                conversationId,
                deletedAt);
    }

    void apply(State s) {
        occurredOn = s.occurredOn();
        occurredAt = s.occurredAt();
        mealSlot = s.mealSlot();
        description = s.description();
        quantity = s.quantity();
        unit = s.unit();
        kcal = s.kcal();
        proteinG = s.proteinG();
        carbsG = s.carbsG();
        fatG = s.fatG();
        sugarG = s.sugarG();
        fibreG = s.fibreG();
        alcoholStd = s.alcoholStd();
        foodItemId = s.foodItemId();
        source = s.source();
        provenance = s.provenance();
        confidence = s.confidence();
        assumptions = new ArrayList<>(s.assumptions());
        conversationId = s.conversationId();
        deletedAt = s.deletedAt();
    }

    UUID getUserId() {
        return userId;
    }

    /** The entry's version, which the database raises with every change (FR-SYNC-02). */
    long getVersion() {
        return version;
    }

    boolean isDeleted() {
        return deletedAt != null;
    }

    void markDeleted(Instant at) {
        deletedAt = at;
    }

    void restore() {
        deletedAt = null;
    }
}
