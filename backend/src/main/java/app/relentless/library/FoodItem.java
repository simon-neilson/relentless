package app.relentless.library;

import app.relentless.common.persistence.AbstractEntity;
import app.relentless.logging.Provenance;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A food in the personal library, with nutrition per unit (FR-FOOD-05). */
@Entity
@Table(name = "food_item")
class FoodItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> aliases;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FoodBasis basis;

    private String servingNote;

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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Column(nullable = false)
    private int useCount;

    private Instant lastUsedAt;
    private Instant archivedAt;

    protected FoodItem() {}

    FoodItem(UUID id, UUID userId, LibraryApi.FoodItemInput input) {
        super(id);
        this.userId = userId;
        set(input);
    }

    void set(LibraryApi.FoodItemInput in) {
        name = in.name().strip();
        aliases = new ArrayList<>(Library.cleanAliases(in.aliases()));
        basis = in.basis();
        servingNote = in.servingNote();
        kcal = in.kcal();
        proteinG = in.proteinG();
        carbsG = in.carbsG();
        fatG = in.fatG();
        sugarG = in.sugarG();
        fibreG = in.fibreG();
        alcoholStd = in.alcoholStd();
        provenance = in.provenance() == null ? Provenance.ESTIMATED : in.provenance();
    }

    void used(Instant at) {
        useCount++;
        lastUsedAt = at;
    }

    UUID getUserId() {
        return userId;
    }

    String getName() {
        return name;
    }

    List<String> getAliases() {
        return aliases;
    }

    FoodBasis getBasis() {
        return basis;
    }

    String getServingNote() {
        return servingNote;
    }

    BigDecimal getKcal() {
        return kcal;
    }

    BigDecimal getProteinG() {
        return proteinG;
    }

    BigDecimal getCarbsG() {
        return carbsG;
    }

    BigDecimal getFatG() {
        return fatG;
    }

    BigDecimal getSugarG() {
        return sugarG;
    }

    BigDecimal getFibreG() {
        return fibreG;
    }

    BigDecimal getAlcoholStd() {
        return alcoholStd;
    }

    Provenance getProvenance() {
        return provenance;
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
