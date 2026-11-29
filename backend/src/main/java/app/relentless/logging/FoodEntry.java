package app.relentless.logging;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A food or drink item eaten on a day (FR-FOOD-01 to FR-FOOD-07). */
@Entity
@Table(name = "food_entry")
class FoodEntry extends AbstractEntity {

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

    @Column(nullable = false)
    private String description;

    private BigDecimal quantity;
    private String unit;

    @Column(nullable = false)
    private BigDecimal kcal;

    @Column(name = "protein_g")
    private BigDecimal proteinG;

    @Column(name = "carbs_g")
    private BigDecimal carbsG;

    @Column(name = "fat_g")
    private BigDecimal fatG;

    @Column(name = "sugar_g")
    private BigDecimal sugarG;

    @Column(name = "fibre_g")
    private BigDecimal fibreG;

    private BigDecimal alcoholStd;
    private UUID foodItemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntrySource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Column(nullable = false)
    private BigDecimal confidence;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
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
