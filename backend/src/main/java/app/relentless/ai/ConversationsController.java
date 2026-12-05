package app.relentless.ai;

import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Conversations with Claude, for every AI task (SPEC §8.5). Replies stream as Server-Sent Events
 * when the app asks for {@code text/event-stream} (§6.6); otherwise they come back as one JSON
 * result.
 */
@RestController
@RequestMapping("/api/v1/conversations")
@Tag(name = "Conversations", description = "Type-or-talk input and every other AI task (§4.16, §6)")
class ConversationsController {

    private static final Logger log = LoggerFactory.getLogger(ConversationsController.class);
    private static final long STREAM_TIMEOUT_MS = 11 * 60 * 1000L;

    private final AgentLoop loop;
    private final ConversationStore store;
    private final PhotoStore photos;
    private final ExecutorService streams = Executors.newVirtualThreadPerTaskExecutor();

    ConversationsController(AgentLoop loop, ConversationStore store, PhotoStore photos) {
        this.loop = loop;
        this.store = store;
        this.photos = photos;
    }

    @PostMapping(
            value = "/{id}/photos",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "sendPhotos",
            summary = "Send photos of a meal or a label, with an optional description",
            description = "For a photo conversation (task photo). Up to 4 JPEG or PNG photos, each under 8 MB."
                    + " They're cleaned of metadata and kept in memory only; nothing is stored (SPEC §9.2). The"
                    + " coach proposes the items as a draft to confirm (FR-FOOD-04).")
    ConversationsApi.TurnResult sendPhotos(
            CurrentUser user,
            @PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestPart("photos")
                    List<org.springframework.web.multipart.MultipartFile> files,
            @org.springframework.web.bind.annotation.RequestPart(value = "text", required = false) String text,
            @io.swagger.v3.oas.annotations.Parameter(
                            description = "Made on the phone, so photos queued offline and sent twice run once")
                    @org.springframework.web.bind.annotation.RequestPart(value = "clientId", required = false)
                    String clientId,
            @io.swagger.v3.oas.annotations.Parameter(
                            description = "When they were taken, for photos queued offline (ISO 8601)")
                    @org.springframework.web.bind.annotation.RequestPart(value = "saidAt", required = false)
                    String saidAt) {
        AgentLoop.Sent sent = AgentLoop.Sent.parse(clientId, saidAt);
        if (files == null || files.isEmpty() || files.size() > PhotoStore.MAX_PHOTOS) {
            throw app.relentless.common.web.Problems.badRequest(
                    "Send between 1 and " + PhotoStore.MAX_PHOTOS + " photos.");
        }
        if (text != null && text.length() > ConversationsApi.MAX_TEXT) {
            throw app.relentless.common.web.Problems.badRequest("The description is too long.");
        }
        loop.checkCanRun(user.id(), id);
        if (loop.received(user.id(), sent)) {
            return result(id, List.of(AgentEvent.duplicate(), AgentEvent.done("ACTIVE")));
        }
        List<UUID> ids = new ArrayList<>();
        for (var file : files) {
            try {
                ids.add(photos.put(user.id(), file.getBytes()));
            } catch (IOException e) {
                throw app.relentless.common.web.Problems.badRequest("A photo couldn't be read.");
            }
        }
        List<AgentEvent> events = new ArrayList<>();
        loop.photos(user.id(), id, ids, text, null, sent, events::add);
        return result(id, events);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "startConversation",
            summary = "Open a conversation for a task",
            description = "For the assistant, today's conversation is reused unless fresh is set, and its messages"
                    + " include the rest of the day's chat: earlier parts of it, photos and back-fills.")
    ConversationsApi.ConversationView start(
            CurrentUser user, @Valid @RequestBody ConversationsApi.StartRequest request) {
        UUID id = loop.start(user.id(), request.task(), Boolean.TRUE.equals(request.fresh()));
        return "assistant".equals(request.task())
                ? store.dayView(user.id(), id, loop::running)
                : store.view(user.id(), id);
    }

    @DeleteMapping("/{id}/failure")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "dismissFailure",
            summary = "Remove a message that got no reply from the Log chat",
            description = "For a conversation whose last turn ended without a reply: the person's message and"
                    + " the note after it stop showing in the chat. The stored history is kept. 409 when the turn"
                    + " got a reply or is still running.")
    void dismissFailure(CurrentUser user, @PathVariable UUID id) {
        loop.dismissFailure(user.id(), id);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getConversation", summary = "A conversation as the chat shows it")
    ConversationsApi.ConversationView get(CurrentUser user, @PathVariable UUID id) {
        return store.view(user.id(), id);
    }

    @PostMapping(value = "/{id}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "sendMessage", summary = "Send what you typed or said, and get the result")
    ConversationsApi.TurnResult message(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ConversationsApi.MessageRequest request) {
        loop.checkCanRun(user.id(), id);
        List<AgentEvent> events = new ArrayList<>();
        loop.message(user.id(), id, request.text(), request.screen(), sent(request), events::add);
        return result(id, events);
    }

    @PostMapping(value = "/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            operationId = "streamMessage",
            summary = "Send what you typed or said, and stream the reply",
            description = "Server-Sent Events, each named after its AgentEvent type, ending with DONE.")
    SseEmitter streamMessage(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ConversationsApi.MessageRequest request) {
        loop.checkCanRun(user.id(), id);
        return stream(sink -> loop.message(user.id(), id, request.text(), request.screen(), sent(request), sink));
    }

    @PostMapping(value = "/{id}/answers", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "sendAnswer", summary = "Answer a question or confirm a change, and get the result")
    ConversationsApi.TurnResult answer(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ConversationsApi.AnswerRequest request) {
        loop.checkCanRun(user.id(), id);
        List<AgentEvent> events = new ArrayList<>();
        loop.answer(user.id(), id, request, events::add);
        return result(id, events);
    }

    @PostMapping(value = "/{id}/answers", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(operationId = "streamAnswer", summary = "Answer a question or confirm a change, and stream the reply")
    SseEmitter streamAnswer(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ConversationsApi.AnswerRequest request) {
        loop.checkCanRun(user.id(), id);
        return stream(sink -> loop.answer(user.id(), id, request, sink));
    }

    private static AgentLoop.Sent sent(ConversationsApi.MessageRequest request) {
        return new AgentLoop.Sent(request.clientId(), request.saidAt());
    }

    private static ConversationsApi.TurnResult result(UUID requested, List<AgentEvent> events) {
        UUID id = events.stream()
                .map(AgentEvent::conversationId)
                .filter(java.util.Objects::nonNull)
                .reduce((a, b) -> b)
                .orElse(requested);
        String status = events.stream()
                .filter(e -> e.type() == AgentEvent.Type.DONE)
                .map(AgentEvent::text)
                .reduce((a, b) -> b)
                .orElse("ACTIVE");
        return new ConversationsApi.TurnResult(
                id, status, events.stream().filter(e -> !e.streamingOnly()).toList());
    }

    private SseEmitter stream(Consumer<Consumer<AgentEvent>> turn) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        streams.submit(KeyUnlock.carry(() -> {
            try {
                turn.accept(event -> {
                    try {
                        emitter.send(
                                SseEmitter.event().name(event.type().name()).data(event, MediaType.APPLICATION_JSON));
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
                emitter.complete();
            } catch (java.io.UncheckedIOException e) {
                log.info("The app stopped listening to a stream");
                emitter.completeWithError(e);
            } catch (RuntimeException e) {
                log.warn("A streamed turn failed: {}", e.getClass().getSimpleName());
                try {
                    emitter.send(SseEmitter.event().name("ERROR").data(AgentEvent.error(AgentLoop.FAILED)));
                    emitter.send(SseEmitter.event().name("DONE").data(AgentEvent.done("ACTIVE")));
                } catch (IOException ignored) {
                    // The app has gone.
                }
                emitter.complete();
            }
        }));
        return emitter;
    }
}
