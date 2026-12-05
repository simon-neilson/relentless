package app.relentless.calendar;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A date a calendar feed brought in (FR-SRC-08). Never a session, a plan or a goal (FR-TRN-45). */
@Entity
@Table(name = "coming_up_item")
class ComingUpItem extends AbstractEntity {

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private UUID feedId;

    @Column(nullable = false, updatable = false)
    private String uidHash;

    @Column(nullable = false)
    private LocalDate startsOn;

    private @Nullable Instant startsAt;

    @Sealed("coming_up_item.title")
    private String title;

    @Column(nullable = false)
    private boolean hidden;

    protected ComingUpItem() {}

    ComingUpItem(UUID id, UUID userId, UUID feedId, String uidHash) {
        super(id);
        this.userId = userId;
        this.feedId = feedId;
        this.uidHash = uidHash;
    }

    UUID getFeedId() {
        return feedId;
    }

    String getUidHash() {
        return uidHash;
    }

    LocalDate getStartsOn() {
        return startsOn;
    }

    @Nullable
    Instant getStartsAt() {
        return startsAt;
    }

    String getTitle() {
        return title;
    }

    boolean isHidden() {
        return hidden;
    }

    void setHidden(boolean hidden) {
        this.hidden = hidden;
    }

    /** @return whether anything changed */
    boolean update(LocalDate startsOn, @Nullable Instant startsAt, String title) {
        boolean changed = !startsOn.equals(this.startsOn)
                || !java.util.Objects.equals(startsAt, this.startsAt)
                || !title.equals(this.title);
        this.startsOn = startsOn;
        this.startsAt = startsAt;
        this.title = title;
        return changed;
    }
}
