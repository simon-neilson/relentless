package app.relentless.ai;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One message, exactly as sent or returned (SPEC §6.5). Append-only. */
@Entity
@Table(name = "conversation_message")
class ConversationMessage extends AbstractEntity {

    enum Role {
        USER,
        ASSISTANT,
        SYSTEM
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID conversationId;

    @Column(nullable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    /** The Messages API message param, as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String content;

    private String displayText;

    @JdbcTypeCode(SqlTypes.JSON)
    private String events;

    private String model;

    protected ConversationMessage() {}

    ConversationMessage(
            UUID id,
            UUID userId,
            UUID conversationId,
            int seq,
            Role role,
            String content,
            String displayText,
            String events,
            String model) {
        super(id);
        this.userId = userId;
        this.conversationId = conversationId;
        this.seq = seq;
        this.role = role;
        this.content = content;
        this.displayText = displayText;
        this.events = events;
        this.model = model;
    }

    UUID getConversationId() {
        return conversationId;
    }

    int getSeq() {
        return seq;
    }

    Role getRole() {
        return role;
    }

    String getContent() {
        return content;
    }

    String getDisplayText() {
        return displayText;
    }

    String getEvents() {
        return events;
    }

    String getModel() {
        return model;
    }
}
