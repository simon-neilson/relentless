package app.relentless.ai;

import app.relentless.ai.ConversationStore.Snapshot;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.TextBlockParam;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Builds a turn's request to Claude, with the task's tools, model settings and the conversation's
 * photos put back, and records each call in the usage ledger (§6.8).
 */
@Component
class ClaudeRequests {

    private final ModelCatalogue models;
    private final ToolRegistry tools;
    private final PhotoStore photos;
    private final UsageLedger ledger;

    ClaudeRequests(ModelCatalogue models, ToolRegistry tools, PhotoStore photos, UsageLedger ledger) {
        this.models = models;
        this.tools = tools;
        this.photos = photos;
        this.ledger = ledger;
    }

    /** Lets a request drop thinking blocks written under an earlier system prompt instead of failing. */
    static final String THINKING_BINDING_BETA = "thinking-binding-controls-2026-08-01";

    /**
     * Puts each photo back in place of its placeholder. A photo no longer held (after {@link
     * PhotoStore#KEEP}) is sent as a note saying so.
     */
    List<MessageParam> withPhotos(UUID userId, List<MessageParam> history) {
        List<MessageParam> out = new ArrayList<>(history.size());
        for (MessageParam message : history) {
            Optional<List<ContentBlockParam>> blocks =
                    message.user().flatMap(u -> u.content().contentBlockParams());
            if (blocks.isEmpty() || blocks.get().stream().noneMatch(ClaudeRequests::isPlaceholder)) {
                out.add(message);
                continue;
            }
            List<ContentBlockParam> expanded = new ArrayList<>();
            for (ContentBlockParam block : blocks.get()) {
                Optional<UUID> id = block.text().flatMap(t -> PhotoStore.fromPlaceholder(t.text()));
                if (id.isEmpty()) {
                    expanded.add(block);
                    continue;
                }
                expanded.add(photos.get(userId, id.get())
                        .map(p -> ContentBlockParam.ofImage(com.anthropic.models.messages.ImageBlockParam.builder()
                                .source(com.anthropic.models.messages.Base64ImageSource.builder()
                                        .data(p.base64Jpeg())
                                        .mediaType(com.anthropic.models.messages.Base64ImageSource.MediaType.IMAGE_JPEG)
                                        .build())
                                .build()))
                        .orElseGet(() -> ContentBlockParam.ofText(TextBlockParam.builder()
                                .text("(A photo was here; it's no longer kept.)")
                                .build())));
            }
            out.add(MessageParam.ofUserOfContentBlockParams(expanded));
        }
        return out;
    }

    private static boolean isPlaceholder(ContentBlockParam block) {
        return block.text().flatMap(t -> PhotoStore.fromPlaceholder(t.text())).isPresent();
    }

    MessageCreateParams params(TaskSettings s, String model, List<TextBlockParam> system, List<MessageParam> history) {
        ModelCatalogue.Model info = models.get(model);
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(s.maxOutputTokens())
                .systemOfTextBlockParams(system)
                .tools(tools.sdkTools(s.task()))
                .messages(history);
        String effort = info.efforts().contains(s.effort()) ? s.effort() : null;
        if (effort != null) {
            params.outputConfig(OutputConfig.builder()
                    .effort(OutputConfig.Effort.of(effort))
                    .build());
        }
        // The system prompt carries the person's context sections and the day, so it changes between
        // turns of one conversation. Earlier thinking blocks are bound to the prompt they were written
        // under, and the API refuses the whole request when that prompt has changed. Dropping just
        // those blocks keeps the conversation going without the old reasoning (§6.5).
        params.putAdditionalBodyProperty(
                "thinking",
                JsonValue.from(
                        Map.of("type", "adaptive", "block_binding", Map.of("prefix_mismatch_behavior", "drop_block"))));
        List<String> betas = new ArrayList<>(List.of(THINKING_BINDING_BETA));
        if (info.serverFallback()) {
            betas.add("server-side-fallback-2026-07-01");
            params.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        params.putAdditionalHeader("anthropic-beta", String.join(",", betas));
        return params.build();
    }

    /** Puts a call in the usage ledger (§6.8). */
    void record(
            UUID userId,
            Snapshot conversation,
            TaskSettings s,
            String model,
            Message response,
            long latencyMs,
            boolean escalated,
            int reused) {
        var usage = response.usage();
        ledger.record(new UsageRecord(
                userId,
                s.task(),
                PersonalAi.recordedModel(model, response),
                conversation.id(),
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L),
                usage.cacheCreationInputTokens().orElse(0L),
                latencyMs,
                escalated,
                reused,
                response.stopReason().map(Object::toString).orElse(null)));
    }

    /** Whether the model reads photos. */
    boolean readsPhotos(String model) {
        return models.get(model).images();
    }

    /**
     * Whether the model has Anthropic's server-side fallback, whose calls aren't streamed: a stream
     * refused part-way carries the partial and a fallback block that the history would have to echo.
     */
    boolean serverFallback(String model) {
        return models.get(model).serverFallback();
    }
}
