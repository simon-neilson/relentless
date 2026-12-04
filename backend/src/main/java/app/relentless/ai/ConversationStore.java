package app.relentless.ai;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.MessageParam;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps conversations (SPEC §6.5). Every message is stored exactly as sent or returned, thinking
 * blocks included, and replayed unchanged; history is append-only. Each call is its own short
 * transaction, so the agent loop never holds one open while Claude thinks.
 */
@Component
class ConversationStore implements TurnWords {

    /** A conversation longer than this continues in a new one, seeded with a summary (§6.5). */
    static final int MAX_MESSAGES = 300;

    /** The tasks whose conversations run in the Log chat. */
    static final Set<String> IN_THE_LOG_CHAT = Set.of("assistant", "photo", "backfill");

    /** Shown after a message whose turn ended without a reply, when the chat is opened again. */
    static final String NO_REPLY =
            "This one didn't get a reply, so nothing from it was saved. Send it again if" + " you still need it.";

    private static final com.fasterxml.jackson.databind.json.JsonMapper SDK_JSON = ObjectMappers.jsonMapper();

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    ConversationStore(
            ConversationRepository conversations,
            ConversationMessageRepository messages,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.conversations = conversations;
        this.messages = messages;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /** What the loop needs to know about a conversation. */
    record Snapshot(UUID id, String task, Conversation.Status status, LocalDate day, Pending pending, UUID continues) {}

    /**
     * The conversation for a task on a day, such as the assistant's for today: the open one, or a
     * new one. A conversation that has grown too long continues in a new one.
     */
    Snapshot forDay(UUID userId, String task, LocalDate day) {
        return bound(userId, () -> {
            Optional<Conversation> open = conversations
                    .findByUserIdAndTaskAndDayAndStatusNotOrderByCreatedAtDesc(
                            userId, task, day, Conversation.Status.CLOSED)
                    .stream()
                    .findFirst();
            if (open.isPresent()
                    && open.get().getStatus() == Conversation.Status.ACTIVE
                    && messages.countByUserIdAndConversationId(
                                    userId, open.get().getId())
                            >= MAX_MESSAGES) {
                open.get().setStatus(Conversation.Status.CLOSED);
                return snapshot(conversations.saveAndFlush(new Conversation(
                        UUID.randomUUID(), userId, task, day, open.get().getId())));
            }
            return snapshot(open.orElseGet(
                    () -> conversations.saveAndFlush(new Conversation(UUID.randomUUID(), userId, task, day, null))));
        });
    }

    /** A new conversation, for tasks that start fresh each time, such as a back-fill. */
    Snapshot create(UUID userId, String task, LocalDate day) {
        return bound(
                userId,
                () -> snapshot(
                        conversations.saveAndFlush(new Conversation(UUID.randomUUID(), userId, task, day, null))));
    }

    /** Whether the stored history ends on the app's system message, with no reply after it. */
    boolean endsWithoutReply(UUID userId, UUID conversationId) {
        return bound(userId, () -> {
            List<ConversationMessage> all = messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId);
            return !all.isEmpty() && all.getLast().getRole() == ConversationMessage.Role.SYSTEM;
        });
    }

    /** Closes a conversation and opens the one that continues it, for the same task and day. */
    Snapshot continueFrom(UUID userId, Snapshot previous) {
        return bound(userId, () -> {
            Conversation old = find(userId, previous.id());
            old.setStatus(Conversation.Status.CLOSED);
            old.setPending(null);
            return snapshot(conversations.saveAndFlush(
                    new Conversation(UUID.randomUUID(), userId, previous.task(), previous.day(), previous.id())));
        });
    }

    Snapshot load(UUID userId, UUID conversationId) {
        return bound(userId, () -> snapshot(find(userId, conversationId)));
    }

    /** The messages to send, in order, exactly as stored. */
    List<MessageParam> history(UUID userId, UUID conversationId) {
        return bound(
                userId,
                () -> messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId).stream()
                        .map(m -> parse(m.getContent()))
                        .toList());
    }

    /**
     * A short summary of an earlier conversation, to seed the one that continues it: what was said
     * and what was saved. A message whose turn got no reply is left out: nothing was done for it,
     * and the person can send it again (the Log chat offers Retry), so the next turn mustn't act on
     * it as well. Anything that turn did save is listed, so it isn't logged twice.
     */
    String summary(UUID userId, UUID conversationId) {
        return bound(userId, () -> {
            List<String> lines = lines(userId, conversationId);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 40), lines.size()));
        });
    }

    /**
     * A conversation as the person read it, every line of it, without the working behind it (the
     * tool calls, thinking and instructions): what's kept once it's past the retention period (D68).
     * Runs in the caller's transaction, bound to the person.
     */
    String transcript(UUID userId, UUID conversationId) {
        return String.join("\n", lines(userId, conversationId));
    }

    private List<String> lines(UUID userId, UUID conversationId) {
        List<ConversationMessage> all = messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId);
        boolean noReply = !all.isEmpty() && all.getLast().getRole() == ConversationMessage.Role.SYSTEM;
        int lastAssistant = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getRole() == ConversationMessage.Role.ASSISTANT) {
                lastAssistant = i;
            }
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            ConversationMessage m = all.get(i);
            boolean person = m.getRole() == ConversationMessage.Role.USER;
            boolean unanswered = noReply && i > lastAssistant;
            if (m.getDisplayText() != null && !(person && unanswered)) {
                lines.add((person ? "Person: " : "Coach: ") + m.getDisplayText());
            }
            lines.addAll(saved(m.getEvents()));
        }
        return lines;
    }

    @Override
    public String saidThisTurn(UUID userId, UUID conversationId) {
        return bound(userId, () -> {
            List<ConversationMessage> all = messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId);
            List<String> said = new ArrayList<>();
            for (int i = all.size() - 1; i >= 0; i--) {
                ConversationMessage m = all.get(i);
                if (m.getRole() == ConversationMessage.Role.ASSISTANT && m.getDisplayText() != null) {
                    break;
                }
                if (m.getRole() == ConversationMessage.Role.USER && m.getDisplayText() != null) {
                    said.addFirst(m.getDisplayText());
                }
            }
            return String.join("\n", said);
        });
    }

    /** What a message's tool calls saved, one line each, from their APPLIED events. */
    private List<String> saved(String events) {
        if (events == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (tools.jackson.databind.JsonNode event : json.readTree(events)) {
            String summary = event.path("applied").path("summary").asString("");
            if ("APPLIED".equals(event.path("type").asString("")) && !summary.isBlank()) {
                out.add("Saved: " + summary);
            }
        }
        return out;
    }

    void append(
            UUID userId,
            UUID conversationId,
            ConversationMessage.Role role,
            MessageParam message,
            String displayText,
            List<AgentEvent> events,
            String model) {
        append(null, userId, conversationId, role, message, displayText, events, model);
    }

    /**
     * As above, with the message's id made on the phone when it has one, so a queued message sent
     * twice is stored once (NFR-UX-06).
     */
    void append(
            UUID id,
            UUID userId,
            UUID conversationId,
            ConversationMessage.Role role,
            MessageParam message,
            String displayText,
            List<AgentEvent> events,
            String model) {
        bound(userId, () -> {
            int seq = (int) messages.countByUserIdAndConversationId(userId, conversationId);
            messages.saveAndFlush(new ConversationMessage(
                    id == null ? UUID.randomUUID() : id,
                    userId,
                    conversationId,
                    seq,
                    role,
                    write(message),
                    displayText,
                    events == null || events.isEmpty() ? null : json.writeValueAsString(events),
                    model));
            return null;
        });
    }

    /** Whether the user has a message with this id, made on the phone. */
    boolean hasMessage(UUID userId, UUID id) {
        return bound(userId, () -> messages.existsByIdAndUserId(id, userId));
    }

    void setState(UUID userId, UUID conversationId, Conversation.Status status, Pending pending) {
        bound(userId, () -> {
            Conversation conversation = find(userId, conversationId);
            conversation.setStatus(status);
            conversation.setPending(pending == null ? null : json.writeValueAsString(pending));
            conversations.flush();
            return null;
        });
    }

    /** The conversation as the chat screen shows it: what the person said, the replies and what was done. */
    ConversationsApi.ConversationView view(UUID userId, UUID conversationId) {
        return bound(userId, () -> {
            Conversation conversation = find(userId, conversationId);
            List<ConversationsApi.ChatMessage> chat =
                    messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId).stream()
                            .map(m -> chatMessage(m, conversation.getTask(), false))
                            .flatMap(Optional::stream)
                            .toList();
            Pending pending = pending(conversation);
            return new ConversationsApi.ConversationView(
                    conversation.getId(),
                    conversation.getTask(),
                    conversation.getStatus().name(),
                    conversation.getDay(),
                    pending == null ? null : pending.question(),
                    chat);
        });
    }

    /**
     * The assistant's conversation as the Log chat shows it: everything said in the chat that day,
     * in order. That's the earlier parts of a conversation that continued in a new one, and the
     * photo and back-fill conversations that ran in the chat. A turn that ended without a reply
     * (a failure, a refusal or a timeout) is followed by a note saying so, unless it's still
     * running, so a message that got nowhere doesn't look answered or lost.
     */
    ConversationsApi.ConversationView dayView(UUID userId, UUID conversationId, Predicate<UUID> running) {
        return bound(userId, () -> {
            Conversation conversation = find(userId, conversationId);
            List<Conversation> day = conversation.getDay() == null
                    ? List.of(conversation)
                    : conversations.findByUserIdAndDayAndTaskInOrderByCreatedAtAsc(
                            userId, conversation.getDay(), IN_THE_LOG_CHAT);
            List<ConversationsApi.ChatMessage> chat = new ArrayList<>();
            for (Conversation part : day) {
                List<ConversationMessage> stored =
                        messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, part.getId());
                boolean noReply = !stored.isEmpty()
                        && stored.getLast().getRole() == ConversationMessage.Role.SYSTEM
                        && !running.test(part.getId());
                // The turn that got no reply: what the person said after the last reply.
                int lastReply = -1;
                for (int i = 0; i < stored.size(); i++) {
                    if (stored.get(i).getRole() == ConversationMessage.Role.ASSISTANT) {
                        lastReply = i;
                    }
                }
                boolean dismissed = noReply && part.getFailureDismissedAt() != null;
                for (int i = 0; i < stored.size(); i++) {
                    boolean unanswered = noReply && i > lastReply;
                    if (unanswered && dismissed) {
                        continue;
                    }
                    chatMessage(stored.get(i), part.getTask(), unanswered).ifPresent(chat::add);
                }
                if (noReply && !dismissed) {
                    ConversationMessage last = stored.getLast();
                    chat.add(new ConversationsApi.ChatMessage(
                            last.getSeq(),
                            "coach",
                            null,
                            List.of(AgentEvent.error(NO_REPLY)),
                            last.getCreatedAt(),
                            part.getId(),
                            part.getTask(),
                            true));
                }
            }
            // Stable, so messages saved in the same instant keep their order.
            chat.sort(Comparator.comparing(ConversationsApi.ChatMessage::at));
            Pending pending = pending(conversation);
            return new ConversationsApi.ConversationView(
                    conversation.getId(),
                    conversation.getTask(),
                    conversation.getStatus().name(),
                    conversation.getDay(),
                    pending == null ? null : pending.question(),
                    chat);
        });
    }

    /**
     * Removes a turn that got no reply from the Log chat (SPEC §7.4 Log): the person's message and
     * the note after it. It stays in the stored history, which is append-only.
     */
    void dismissFailure(UUID userId, UUID conversationId, Predicate<UUID> running, Instant now) {
        bound(userId, () -> {
            Conversation conversation = find(userId, conversationId);
            List<ConversationMessage> stored =
                    messages.findByUserIdAndConversationIdOrderBySeqAsc(userId, conversationId);
            if (stored.isEmpty()
                    || stored.getLast().getRole() != ConversationMessage.Role.SYSTEM
                    || running.test(conversationId)) {
                throw Problems.conflict("That message got a reply, or is still being worked on.");
            }
            if (conversation.getFailureDismissedAt() == null) {
                conversation.setFailureDismissedAt(now);
                conversations.flush();
            }
            return null;
        });
    }

    private Optional<ConversationsApi.ChatMessage> chatMessage(ConversationMessage m, String task, boolean failed) {
        if (m.getDisplayText() == null && m.getEvents() == null) {
            return Optional.empty();
        }
        return Optional.of(new ConversationsApi.ChatMessage(
                m.getSeq(),
                m.getRole() == ConversationMessage.Role.USER ? "person" : "coach",
                m.getDisplayText(),
                m.getEvents() == null ? List.of() : List.of(json.readValue(m.getEvents(), AgentEvent[].class)),
                m.getCreatedAt(),
                m.getConversationId(),
                task,
                failed && m.getRole() == ConversationMessage.Role.USER));
    }

    // --- Internals ---

    private Conversation find(UUID userId, UUID conversationId) {
        return conversations
                .findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> Problems.notFound("No such conversation"));
    }

    private Snapshot snapshot(Conversation c) {
        return new Snapshot(c.getId(), c.getTask(), c.getStatus(), c.getDay(), pending(c), c.getContinues());
    }

    private Pending pending(Conversation c) {
        return c.getPending() == null ? null : json.readValue(c.getPending(), Pending.class);
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    static String write(MessageParam message) {
        try {
            return SDK_JSON.writeValueAsString(message);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Can't write a message", e);
        }
    }

    static MessageParam parse(String content) {
        try {
            return SDK_JSON.readValue(content, MessageParam.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Can't read a stored message", e);
        }
    }

    /**
     * What a paused loop waits for: an answer to a question, or a confirmation, for one tool call.
     *
     * @param results results of the other tool calls in the same assistant message, already run
     * @param events what those calls did, for the chat record
     * @param model the model the turn was on, which may be the escalation model
     */
    record Pending(
            String toolUseId,
            String toolName,
            tools.jackson.databind.JsonNode input,
            AgentEvent.Question question,
            List<PendingResult> results,
            List<AgentEvent> events,
            String model,
            boolean escalated,
            tools.jackson.databind.JsonNode screen) {}

    record PendingResult(String toolUseId, String content, boolean error) {}
}
