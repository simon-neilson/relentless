package app.relentless.calendar;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A calendar a person subscribes to by its iCal link (FR-SRC-08). The link is a secret: anyone who
 * has it can read the calendar, so it's sealed and never returned.
 */
@Entity
@Table(name = "calendar_feed")
class CalendarFeed extends AbstractEntity {

    enum Status {
        OK,
        FAILING
    }

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Sealed("calendar_feed.name")
    private String name;

    @Sealed("calendar_feed.url")
    private String url;

    @Sealed("calendar_feed.host")
    private String host;

    private @Nullable UUID categoryId;

    @Column(nullable = false)
    private boolean leaveOutRepeats = true;

    @Sealed("calendar_feed.only_words")
    private @Nullable String onlyWords;

    @Sealed("calendar_feed.leave_out_words")
    private @Nullable String leaveOutWords;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OK;

    private @Nullable Instant lastReadAt;
    private @Nullable String lastError;

    protected CalendarFeed() {}

    CalendarFeed(UUID id, UUID userId, String name, String url, String host) {
        super(id);
        this.userId = userId;
        this.name = name;
        this.url = url;
        this.host = host;
    }

    UUID getUserId() {
        return userId;
    }

    String getName() {
        return name;
    }

    void setName(String name) {
        this.name = name;
    }

    String getUrl() {
        return url;
    }

    String getHost() {
        return host;
    }

    @Nullable
    UUID getCategoryId() {
        return categoryId;
    }

    void setCategoryId(@Nullable UUID categoryId) {
        this.categoryId = categoryId;
    }

    boolean isLeaveOutRepeats() {
        return leaveOutRepeats;
    }

    void setLeaveOutRepeats(boolean leaveOutRepeats) {
        this.leaveOutRepeats = leaveOutRepeats;
    }

    @Nullable
    String getOnlyWords() {
        return onlyWords;
    }

    void setOnlyWords(@Nullable String onlyWords) {
        this.onlyWords = onlyWords;
    }

    @Nullable
    String getLeaveOutWords() {
        return leaveOutWords;
    }

    void setLeaveOutWords(@Nullable String leaveOutWords) {
        this.leaveOutWords = leaveOutWords;
    }

    Status getStatus() {
        return status;
    }

    @Nullable
    Instant getLastReadAt() {
        return lastReadAt;
    }

    @Nullable
    String getLastError() {
        return lastError;
    }

    void read(Instant at) {
        status = Status.OK;
        lastReadAt = at;
        lastError = null;
    }

    /** Keeps its items, and tries again at the next read (FR-SRC-08). */
    void failed(Instant at, String reason) {
        status = Status.FAILING;
        lastReadAt = at;
        lastError = reason;
    }
}
