package app.relentless.context.ai;

import app.relentless.coach.usage.BudgetService;
import app.relentless.coach.usage.TokenUsage;
import app.relentless.coach.usage.UsageOutcome;
import app.relentless.coach.usage.UsageRecord;
import app.relentless.coach.usage.UsageRecorder;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.context.ai.ContextAiProperties.Task;
import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks Claude through the official SDK (SPEC §6.1), with the answer held to a JSON schema by
 * structured outputs (§6.4).
 *
 * <p>The request goes from the most stable part to the most changeable, with the cache breakpoint
 * after the reference (§6.3). The stop reason is checked before the content is read. A refusal, a
 * cut-off answer or one that isn't the JSON asked for is retried once on the task's escalation
 * model (FR-AI-03); Sonnet and Opus also use Anthropic's server-side fallback on a refusal (§6.6).
 * The SDK itself retries rate limits and server errors with backoff.
 *
 * <p>Logs carry the task, the model and token counts only, never prompts or answers (NFR-OBS-01).
 */
@Component
class ClaudeContextModel implements ContextModel {

    private static final Logger log = LoggerFactory.getLogger(ClaudeContextModel.class);

    private final ObjectProvider<AnthropicClient> client;
    private final ContextAiProperties properties;
    private final ConsentService consents;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;
    private final ObjectProvider<BudgetService> budget;
    private final ObjectProvider<UsageRecorder> usage;
    private final Clock clock;

    ClaudeContextModel(
            ObjectProvider<AnthropicClient> client,
            ContextAiProperties properties,
            ConsentService consents,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json,
            ObjectProvider<BudgetService> budget,
            ObjectProvider<UsageRecorder> usage,
            Clock clock) {
        this.client = client;
        this.properties = properties;
        this.consents = consents;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
        this.budget = budget;
        this.usage = usage;
        this.clock = clock;
    }

    @Override
    public JsonNode generate(Request request) {
        Task task = properties.tasks().get(request.task());
        if (task == null) {
            throw new IllegalStateException("No settings for the AI task " + request.task());
        }
        requireAiConsent(request.userId());
        // The monthly AI budget (FR-SET-04): 429 once it's used up.
        // INTEGRATION(M4): use ai.BudgetGuard once the AI core lands.
        budget.ifAvailable(b -> b.requireAvailable(request.userId()));

        JsonNode answer = attempt(request, task, task.model(), false);
        if (answer == null && StringUtils.hasText(task.escalation())) {
            log.info("Escalating a {} request from {} to {}", request.task(), task.model(), task.escalation());
            answer = attempt(request, task, task.escalation(), true);
        }
        if (answer == null) {
            throw unavailable();
        }
        return answer;
    }

    /** The answer, or null when this model refused, was cut off or didn't return the JSON asked for. */
    private JsonNode attempt(Request request, Task task, String model, boolean escalated) {
        Message response;
        long started = System.nanoTime();
        try {
            response = client.getObject()
                    .messages()
                    .create(
                            params(request, task, model),
                            RequestOptions.builder().timeout(task.timeout()).build());
        } catch (UnauthorizedException e) {
            log.error("Claude rejected the API key for a {} request", request.task());
            throw unavailable();
        } catch (RateLimitException e) {
            log.warn("Claude rate limit on a {} request", request.task());
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "The coach is busy just now. Try again in a minute.");
        } catch (AnthropicServiceException e) {
            log.warn("Claude answered {} to a {} request on {}", e.statusCode(), request.task(), model);
            throw unavailable();
        } catch (AnthropicIoException e) {
            log.warn("Couldn't reach Claude for a {} request", request.task());
            throw unavailable();
        } catch (AnthropicException e) {
            // Anything else from the SDK, such as no API key being set in this environment.
            log.error(
                    "Claude call failed for a {} request: {}",
                    request.task(),
                    e.getClass().getSimpleName());
            throw unavailable();
        }
        StopReason stopped = response.stopReason().orElse(StopReason.END_TURN);
        // Every call goes in the usage ledger, with its cost (§6.8).
        // INTEGRATION(M4): M4's ai.usage.UsageLedger takes over from M8's recorder.
        Duration latency = Duration.ofNanos(System.nanoTime() - started);
        usage.ifAvailable(recorder -> recorder.record(
                request.userId(),
                new UsageRecord(
                        request.task(),
                        model,
                        new TokenUsage(
                                response.usage().inputTokens(),
                                response.usage().outputTokens(),
                                response.usage().cacheReadInputTokens().orElse(0L),
                                response.usage().cacheCreationInputTokens().orElse(0L)),
                        latency,
                        escalated,
                        false,
                        stopped.equals(StopReason.END_TURN)
                                ? UsageOutcome.OK
                                : stopped.equals(StopReason.REFUSAL) ? UsageOutcome.REFUSED : UsageOutcome.FAILED,
                        clock.instant())));
        log.info(
                "{} on {}: {} ms, {} in, {} out, {} cache read, stop {}",
                request.task(),
                model,
                (System.nanoTime() - started) / 1_000_000,
                response.usage().inputTokens(),
                response.usage().outputTokens(),
                response.usage().cacheReadInputTokens().orElse(0L),
                response.stopReason().map(StopReason::asString).orElse("none"));

        if (!stopped.equals(StopReason.END_TURN)) {
            return null;
        }
        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        try {
            JsonNode answer = json.readTree(text);
            return answer != null && answer.isObject() ? answer : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private MessageCreateParams params(Request request, Task task, String model) {
        List<TextBlockParam> system = new ArrayList<>();
        boolean hasReference = StringUtils.hasText(request.reference());
        TextBlockParam.Builder instructions = TextBlockParam.builder().text(request.instructions());
        if (!hasReference) {
            instructions.cacheControl(CacheControlEphemeral.builder().build());
        }
        system.add(instructions.build());
        if (hasReference) {
            system.add(TextBlockParam.builder()
                    .text(request.reference())
                    .cacheControl(CacheControlEphemeral.builder().build())
                    .build());
        }

        JsonOutputFormat.Schema.Builder schema = JsonOutputFormat.Schema.builder();
        for (Map.Entry<String, Object> entry : request.schema().entrySet()) {
            schema.putAdditionalProperty(entry.getKey(), JsonValue.from(entry.getValue()));
        }

        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(task.maxOutputTokens())
                .systemOfTextBlockParams(system)
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.of(task.effort()))
                        .format(JsonOutputFormat.builder()
                                .schema(schema.build())
                                .build())
                        .build());

        if (request.attachment() == null) {
            params.addUserMessage(request.input());
        } else {
            // The document goes before the text that says what to do with it.
            params.addUserMessageOfContentBlockParams(List.of(
                    ContentBlockParam.ofDocument(DocumentBlockParam.builder()
                            .base64Source(Base64.getEncoder()
                                    .encodeToString(request.attachment().pdf()))
                            .title(request.attachment().title())
                            .build()),
                    ContentBlockParam.ofText(
                            TextBlockParam.builder().text(request.input()).build())));
        }
        // Anthropic's own fallback when a safety classifier declines a request (§6.6).
        params.putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01");
        params.putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        return params.build();
    }

    /** Health information only goes to Anthropic with the user's consent (SPEC §9.4). */
    private void requireAiConsent(UUID userId) {
        Boolean agreed = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return consents.isCurrent(userId, ConsentKind.AI_PROCESSING);
        });
        if (!Boolean.TRUE.equals(agreed)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to AI processing first, in Data & privacy.");
        }
    }

    private static ErrorResponseException unavailable() {
        return Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "The coach couldn't do that just now. Try again.");
    }
}
