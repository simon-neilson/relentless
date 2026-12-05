package app.relentless.library;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import app.relentless.logging.Provenance;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A food in the personal library, with nutrition per unit (FR-FOOD-05). */
@Entity
@Table(name = "food_item")
class FoodItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("food_item.name")
    @Column(nullable = false)
    private String name;

    @Sealed("food_item.aliases")
    @Column(nullable = false)
    private List<String> aliases;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FoodBasis basis;

    @Sealed("food_item.serving_note")
    private String servingNote;

    /** One standard serve in grams or millilitres, for a food per 100 g or per 100 ml (D76). */
    @Sealed("food_item.serve_size")
    private BigDecimal serveSize;

    @Sealed("food_item.kcal")
    @Column(nullable = false)
    private BigDecimal kcal;

    @Sealed("food_item.protein_g")
    @Column(name = "protein_g")
    private BigDecimal proteinG;

    @Sealed("food_item.carbs_g")
    @Column(name = "carbs_g")
    private BigDecimal carbsG;

    @Sealed("food_item.fat_g")
    @Column(name = "fat_g")
    private BigDecimal fatG;

    @Sealed("food_item.sugar_g")
    @Column(name = "sugar_g")
    private BigDecimal sugarG;

    @Sealed("food_item.fibre_g")
    @Column(name = "fibre_g")
    private BigDecimal fibreG;

    @Sealed("food_item.alcohol_std")
    private BigDecimal alcoholStd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Sealed("food_item.use_count")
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

    protected FoodItem() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 120);
        ValueChecks.text("serving note", servingNote, 0, 120);
        ValueChecks.required("kcal", kcal);
        ValueChecks.atLeast("serve size", serveSize, 0);
        for (BigDecimal value : new BigDecimal[] {kcal, proteinG, carbsG, fatG, sugarG, fibreG, alcoholStd}) {
            ValueChecks.atLeast("nutrition", value, 0);
        }
        ValueChecks.atLeast("use count", useCount, 0);
    }

    FoodItem(UUID id, UUID userId, LibraryApi.FoodItemInput input) {
        super(id);
        this.userId = userId;
        set(input);
    }

    void set(LibraryApi.FoodItemInput in) {
        version++;
        name = in.name().strip();
        aliases = new ArrayList<>(Library.cleanAliases(in.aliases()));
        basis = in.basis();
        servingNote = in.servingNote();
        serveSize = basis == FoodBasis.PER_100G || basis == FoodBasis.PER_100ML
                ? ValueChecks.scaled(in.serveSize(), 1)
                : null;
        kcal = ValueChecks.scaled(in.kcal(), 1);
        proteinG = ValueChecks.scaled(in.proteinG(), 1);
        carbsG = ValueChecks.scaled(in.carbsG(), 1);
        fatG = ValueChecks.scaled(in.fatG(), 1);
        sugarG = ValueChecks.scaled(in.sugarG(), 1);
        fibreG = ValueChecks.scaled(in.fibreG(), 1);
        alcoholStd = ValueChecks.scaled(in.alcoholStd(), 2);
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

    BigDecimal getServeSize() {
        return serveSize;
    }

    /** Sets the standard serve, for a food per 100 g or per 100 ml that has none yet (D76). */
    void setServeSize(BigDecimal serveSize) {
        this.serveSize = serveSize;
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

    long getVersion() {
        return version;
    }

    void setArchivedAt(Instant archivedAt) {
        version++;
        this.archivedAt = archivedAt;
    }
}
