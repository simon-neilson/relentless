package app.relentless.library;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The nutritionist's estimate for a food, per one unit of its basis (FR-FOOD-09). */
@Entity
@Table(name = "food_estimate")
class FoodEstimate extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01), so FoodEstimates finds a food in code.

    @Sealed("food_estimate.food_normalised")
    @Column(nullable = false)
    private String foodNormalised;

    @Sealed("food_estimate.basis")
    @Column(nullable = false)
    private String basis;

    @Sealed("food_estimate.description")
    @Column(nullable = false)
    private String description;

    @Sealed("food_estimate.protein_g")
    @Column(name = "protein_g")
    private BigDecimal proteinG;

    @Sealed("food_estimate.carbs_g")
    @Column(name = "carbs_g")
    private BigDecimal carbsG;

    @Sealed("food_estimate.fat_g")
    @Column(name = "fat_g")
    private BigDecimal fatG;

    @Sealed("food_estimate.sugar_g")
    @Column(name = "sugar_g")
    private BigDecimal sugarG;

    @Sealed("food_estimate.fibre_g")
    @Column(name = "fibre_g")
    private BigDecimal fibreG;

    @Sealed("food_estimate.alcohol_std")
    @Column(name = "alcohol_std")
    private BigDecimal alcoholStd;

    @Sealed("food_estimate.confidence")
    private BigDecimal confidence;

    @Sealed("food_estimate.assumptions")
    @Column(nullable = false)
    private List<String> assumptions;

    @Column(nullable = false)
    private String model;

    @Sealed("food_estimate.hits")
    @Column(nullable = false)
    private Integer hits = 0;

    private Instant lastHitAt;

    protected FoodEstimate() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("food", foodNormalised, 1, 200);
        ValueChecks.text("basis", basis, 1, 30);
        ValueChecks.text("description", description, 1, 200);
        for (BigDecimal value : new BigDecimal[] {proteinG, carbsG, fatG, sugarG, fibreG, alcoholStd}) {
            ValueChecks.required("nutrition", value);
            ValueChecks.atLeast("nutrition", value, 0);
        }
        ValueChecks.between("confidence", confidence, 0, 1);
        ValueChecks.atLeast("hits", hits, 0);
    }

    FoodEstimate(UUID id, UUID userId, String foodNormalised, String basis) {
        super(id);
        this.userId = userId;
        this.foodNormalised = foodNormalised;
        this.basis = basis;
    }

    void set(
            String description,
            FoodEstimates.PerUnit perUnit,
            BigDecimal confidence,
            List<String> assumptions,
            String model) {
        this.description = description;
        this.proteinG = perUnit.proteinG();
        this.carbsG = perUnit.carbsG();
        this.fatG = perUnit.fatG();
        this.sugarG = perUnit.sugarG();
        this.fibreG = perUnit.fibreG();
        this.alcoholStd = perUnit.alcoholStd();
        this.confidence = ValueChecks.scaled(confidence, 2);
        this.assumptions = assumptions == null ? List.of() : List.copyOf(assumptions);
        this.model = model;
    }

    void hit(Instant at) {
        hits++;
        lastHitAt = at;
    }

    String getFoodNormalised() {
        return foodNormalised;
    }

    String getBasis() {
        return basis;
    }

    String getDescription() {
        return description;
    }

    FoodEstimates.PerUnit perUnit() {
        return new FoodEstimates.PerUnit(proteinG, carbsG, fatG, sugarG, fibreG, alcoholStd);
    }

    BigDecimal getConfidence() {
        return confidence;
    }

    List<String> getAssumptions() {
        return assumptions;
    }

    String getModel() {
        return model;
    }

    int getHits() {
        return hits;
    }

    Instant getLastHitAt() {
        return lastHitAt;
    }
}
