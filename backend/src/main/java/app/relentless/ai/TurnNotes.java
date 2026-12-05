package app.relentless.ai;

import com.anthropic.models.messages.MessageParam;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * The notes a turn adds for Claude alongside what the person said: the local time, the day's log
 * (FR-FOOD-10), a message sent late from a queue (NFR-UX-06), and a warning sign the app is
 * prompting care for (FR-COACH-09).
 */
@Component
class TurnNotes {

    /** How long after it was written a message counts as sent late, from a queue. */
    static final Duration LATE = Duration.ofMinutes(2);

    /**
     * Tells Claude that the app is showing a prompt to seek care for what the person wrote, so its
     * reply fits it (FR-COACH-09). {@code %s} is the signs.
     */
    static final String WARNING_SIGNS = " What they wrote mentions a possible warning sign (%s), and the app is"
            + " showing them a prompt to seek medical care with your reply. Still do what they asked. Then say"
            + " plainly, in a sentence, that this needs checking. Don't tell them it's probably nothing, and"
            + " don't diagnose.";

    private final ConversationStore store;
    private final PromptAssembler prompts;
    private final RedFlags redFlags;
    private final TurnSetup setup;
    private final Clock clock;

    TurnNotes(ConversationStore store, PromptAssembler prompts, RedFlags redFlags, TurnSetup setup, Clock clock) {
        this.store = store;
        this.prompts = prompts;
        this.redFlags = redFlags;
        this.setup = setup;
        this.clock = clock;
    }

    /**
     * Appends the mid-conversation note. With {@code withLog}, it also lists the log day's entries
     * as they stand, and those removed, so the assistant can tell a new entry from more of one
     * already there (FR-FOOD-10) without a call to read the day first, and doesn't go by what the
     * conversation says about entries since changed or removed in the app. With a {@code warning}, it says a prompt to seek care
     * is showing (FR-COACH-09).
     */
    void append(
            UUID userId,
            UUID conversationId,
            TurnSetup.Turn turn,
            JsonNode screen,
            AgentLoop.Sent sent,
            boolean withLog,
            Optional<Warning> warning) {
        Instant at = clock.instant();
        String now = prompts.now(at, turn.zone(), turn.day(), turn.dayStatus(), screen);
        if (sent.saidAt() != null && sent.saidAt().isBefore(at.minus(LATE))) {
            now += " " + prompts.queued(sent.saidAt(), turn.zone());
        }
        if (warning.isPresent()) {
            now += warning.get().note();
        }
        if (withLog) {
            now += prompts.dayLog(turn.day(), setup.dayLog(userId, turn.day()));
        }
        store.append(
                userId, conversationId, ConversationMessage.Role.SYSTEM, MessageParam.ofSystem(now), null, null, null);
    }

    /**
     * A warning sign in what the person wrote in the Log chat (FR-COACH-09): the prompt to seek
     * care that the app shows, and the note that tells Claude it's showing.
     */
    record Warning(AgentEvent event, String note) {}

    Optional<Warning> warning(String task, String text) {
        if (!ConversationStore.IN_THE_LOG_CHAT.contains(task)) {
            return Optional.empty();
        }
        List<RedFlags.Sign> signs = redFlags.scan(text);
        return redFlags.alert(signs)
                .map(alert -> new Warning(AgentEvent.alert(alert), WARNING_SIGNS.formatted(RedFlags.names(signs))));
    }

    /** The events kept with what the person said: the prompt to seek care first, if there is one. */
    static List<AgentEvent> withWarning(Optional<Warning> warning, List<AgentEvent> events) {
        if (warning.isEmpty()) {
            return events;
        }
        List<AgentEvent> all = new ArrayList<>();
        all.add(warning.get().event());
        all.addAll(events);
        return all;
    }
}
