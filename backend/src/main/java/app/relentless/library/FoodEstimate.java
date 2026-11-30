package app.relentless.library;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The nutritionist's estimate for a food, per one unit of its basis (FR-FOOD-09). */
@Entity
@Table(name = "food_estimate")
class FoodEstimate extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String foodNormalised;

    @Column(nullable = false)
    private String basis;

    @Column(nullable = false)
    private String description;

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

    @Column(name = "alcohol_std")
    private BigDecimal alcoholStd;

    private BigDecimal confidence;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<String> assumptions;

    @Column(nullable = false)
    private String model;

    @Column(nullable = false)
    private int hits;

    private Instant lastHitAt;

    protected FoodEstimate() {}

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
        this.confidence = confidence;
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
