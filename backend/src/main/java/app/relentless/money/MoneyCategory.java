package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import app.relentless.money.MoneyStarters.CategoryKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One of a person's spending categories (FR-MON-04): data, copied from a starter or their own. */
@Entity
@Table(name = "money_category")
class MoneyCategory extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    private @Nullable UUID parentId;

    @Sealed("money_category.name")
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategoryKind kind;

    @Column(nullable = false)
    private String icon;

    private @Nullable String starterKey;

    @Column(nullable = false)
    private int position;

    private @Nullable Instant archivedAt;

    protected MoneyCategory() {}

    MoneyCategory(
            UUID id,
            UUID userId,
            @Nullable UUID parentId,
            String name,
            CategoryKind kind,
            String icon,
            @Nullable String starterKey,
            int position) {
        super(id);
        this.userId = userId;
        this.parentId = parentId;
        this.name = name;
        this.kind = kind;
        this.icon = icon;
        this.starterKey = starterKey;
        this.position = position;
    }

    @Nullable
    UUID getParentId() {
        return parentId;
    }

    String getName() {
        return name;
    }

    CategoryKind getKind() {
        return kind;
    }

    String getIcon() {
        return icon;
    }

    @Nullable
    String getStarterKey() {
        return starterKey;
    }

    int getPosition() {
        return position;
    }

    @Nullable
    Instant getArchivedAt() {
        return archivedAt;
    }

    void rename(String name) {
        this.name = name;
    }

    void setParentId(@Nullable UUID parentId) {
        this.parentId = parentId;
    }

    void setKind(CategoryKind kind) {
        this.kind = kind;
    }

    void setIcon(String icon) {
        this.icon = icon;
    }

    void setPosition(int position) {
        this.position = position;
    }

    void archive(Instant at) {
        this.archivedAt = at;
    }

    void restore() {
        this.archivedAt = null;
    }
}
