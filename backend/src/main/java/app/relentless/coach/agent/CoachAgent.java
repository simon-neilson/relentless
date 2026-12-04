package app.relentless.coach.agent;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.ModelCatalogue;
import app.relentless.ai.PersonalAiException;
import app.relentless.coach.CoachTaskSettings;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.CoachToolbox;
import app.relentless.coach.tools.RunNotes;
import app.relentless.coach.tools.StatRefs;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.coach.usage.TokenUsage;
import app.relentless.coach.usage.UsageOutcome;
import app.relentless.coach.usage.UsageRecord;
import app.relentless.coach.usage.UsageRecorder;
import com.anthropic.core.JsonValue;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's agent loop on the Messages API with tool use (SPEC §6.1, D4).
 *
 * <p>Each round sends the conversation, streams the answer, records the call in the usage ledger
 * and runs any tools Claude asked for. History is append-only (§6.5): every assistant turn goes back
 * exactly as it came, thinking blocks included. A refusal goes to Anthropic's server-side fallback, or
 * on a model without one (Haiku) to the task's escalation model (§6.6); a finished answer is checked once more, and sent back to be fixed if the check finds a
 * problem and the task allows it ({@link CoachTaskSettings#maxCorrections()}).
 *
 * <p>It runs apart from the AI core's conversational {@code ai.AgentLoop}: coaching is a one-off
 * report with a citation check and a correction round, not a conversation with pausing tools. It
 * shares the rest of the AI core: the budget ({@code ai.BudgetGuard}), the usage ledger, the task
 * settings and the tools ({@link app.relentless.coach.tools.ConnectedTools}). Moving it onto the
 * agent loop is deferred; see docs/history/integration-pass.md.
 */
@Component
public class CoachAgent {

    /** Lets a refused request be retried on another model on Anthropic's side (SPEC §6.6). */
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private static final Logger log = LoggerFactory.getLogger(CoachAgent.class);

    private final AiGateway gateway;
    private final UsageRecorder ledger;
    private final CoachToolbox toolbox;
    private final JsonMapper json;
    private final Clock clock;
    private final ModelCatalogue models;

    CoachAgent(
            AiGateway gateway,
            UsageRecorder ledger,
            CoachToolbox toolbox,
            JsonMapper json,
            Clock clock,
            ModelCatalogue models) {
        this.gateway = gateway;
        this.ledger = ledger;
        this.toolbox = toolbox;
        this.json = json;
        this.clock = clock;
        this.models = models;
    }

    public AgentResult run(AgentRequest request, AgentListener listener) {
        CoachTaskSettings settings = request.settings();
        Instant deadline = clock.instant().plus(settings.timeout());
        List<BetaMessageParam> messages = new ArrayList<>(request.messages());
        List<BetaTool> tools =
                request.tools().stream().map(CoachAgent::toBetaTool).toList();
        StatRefs refs = new StatRefs();
        RunNotes notes = new RunNotes();
        TokenUsage total = TokenUsage.NONE;
        int corrections = 0;
        String model = settings.model();
        boolean escalated = false;

        for (int round = 0; round < settings.maxToolRounds() + settings.maxCorrections() + 1; round++) {
            Duration left = Duration.between(clock.instant(), deadline);
            if (left.isNegative() || left.isZero()) {
                throw new CoachAiException(CoachAiException.Failure.TIMEOUT, "The coach ran out of time");
            }
            listener.onPhase(AgentListener.Phase.THINKING);
            AtomicBoolean streamed = new AtomicBoolean();
            Instant sent = clock.instant();
            BetaMessage message = send(
                    request,
                    params(settings, model, serverFallback(model), request, tools, messages),
                    left,
                    deadline,
                    delta -> {
                        streamed.set(true);
                        listener.onText(delta);
                    });
            TokenUsage used = tokens(message.usage());
            total = total.plus(used);
            BetaStopReason stop = message.stopReason().orElse(BetaStopReason.END_TURN);
            record(request, message, used, stop, Duration.between(sent, clock.instant()));
            if (stop.equals(BetaStopReason.REFUSAL) && !escalated && settings.escalation() != null) {
                // A model with no server-side fallback (Haiku) declined: the run carries on on the
                // task's escalation model (SPEC §6.6, FR-AI-03). The declined turn isn't kept.
                log.info(
                        "Coach run for {} escalated from {} after a refusal",
                        settings.task().key(),
                        model);
                model = settings.escalation();
                escalated = true;
                if (streamed.get()) {
                    listener.onReset();
                }
                continue;
            }
            messages.add(message.toParam());

            if (stop.equals(BetaStopReason.REFUSAL)) {
                throw new CoachAiException(CoachAiException.Failure.REFUSED, "Claude declined");
            }
            if (stop.equals(BetaStopReason.MAX_TOKENS)) {
                throw new CoachAiException(CoachAiException.Failure.TRUNCATED, "The answer hit its length limit");
            }
            if (stop.equals(BetaStopReason.PAUSE_TURN)) {
                // A long turn paused on Anthropic's side: send it back as it is to carry on.
                continue;
            }
            if (stop.equals(BetaStopReason.TOOL_USE)) {
                if (round >= settings.maxToolRounds()) {
                    throw new CoachAiException(CoachAiException.Failure.TOO_MANY_STEPS, "Too many tool rounds");
                }
                if (streamed.get()) {
                    listener.onReset();
                }
                listener.onPhase(AgentListener.Phase.CHECKING_DATA);
                messages.add(BetaMessageParam.ofUserOfContentBlockParams(runTools(request, message, refs, notes)));
                continue;
            }

            String text = text(message);
            List<String> problems =
                    request.check() == null ? List.of() : request.check().apply(text, refs);
            if (!problems.isEmpty() && corrections < settings.maxCorrections()) {
                corrections++;
                log.info(
                        "Coach answer for {} sent back to fix {} citation problems",
                        settings.task().key(),
                        problems.size());
                listener.onReset();
                listener.onPhase(AgentListener.Phase.REVISING);
                messages.add(BetaMessageParam.ofUser(correction(problems)));
                continue;
            }
            return new AgentResult(
                    text, List.copyOf(messages), refs, notes, modelOf(message), total, corrections, problems);
        }
        throw new CoachAiException(CoachAiException.Failure.TOO_MANY_STEPS, "Too many rounds");
    }

    /**
     * The request for one round. Tools, then system, then messages, so the cached prefix stays put
     * (§6.3). Anthropic's server-side fallback is asked for only on a model that has one (§6.6).
     */
    static MessageCreateParams params(
            CoachTaskSettings settings,
            String model,
            boolean serverFallback,
            AgentRequest request,
            List<BetaTool> tools,
            List<BetaMessageParam> messages) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(model)
                .maxTokens(settings.maxOutputTokens())
                .systemOfBetaTextBlockParams(request.system())
                .messages(messages)
                .outputConfig(BetaOutputConfig.builder()
                        .effort(effort(settings.effort()))
                        .build());
        if (serverFallback) {
            builder.fallbacksDefault().addBeta(FALLBACK_BETA);
        }
        tools.forEach(builder::addTool);
        return builder.build();
    }

    private boolean serverFallback(String model) {
        return models.find(model).map(ModelCatalogue.Model::serverFallback).orElse(false);
    }

    private BetaMessage send(
            AgentRequest request,
            MessageCreateParams params,
            Duration left,
            Instant deadline,
            java.util.function.Consumer<String> onText) {
        Instant started = clock.instant();
        try {
            return gateway.send(
                    new AiCall(request.userId(), request.settings().task().key()), params, left, onText);
        } catch (PersonalAiException e) {
            log.warn(
                    "Own AI call for {} failed: {}",
                    request.settings().task().key(),
                    e.getClass().getSimpleName());
            throw CoachAiException.ownAi(e);
        } catch (AnthropicException e) {
            boolean outOfTime = !clock.instant().isBefore(deadline);
            log.warn(
                    "Claude call for {} failed after {} ms: {}",
                    request.settings().task().key(),
                    Duration.between(started, clock.instant()).toMillis(),
                    e.getClass().getSimpleName());
            throw new CoachAiException(
                    outOfTime ? CoachAiException.Failure.TIMEOUT : CoachAiException.Failure.UNAVAILABLE,
                    "Claude couldn't be reached",
                    e);
        }
    }

    private void record(
            AgentRequest request, BetaMessage message, TokenUsage used, BetaStopReason stop, Duration latency) {
        UsageOutcome outcome = stop.equals(BetaStopReason.REFUSAL) ? UsageOutcome.REFUSED : UsageOutcome.OK;
        ledger.record(
                request.userId(),
                new UsageRecord(
                        request.settings().task().key(),
                        modelOf(message),
                        used,
                        latency,
                        false,
                        false,
                        outcome,
                        clock.instant()));
    }

    /** Runs every tool Claude asked for and answers them all in one message (parallel tool use). */
    private List<BetaContentBlockParam> runTools(
            AgentRequest request, BetaMessage message, StatRefs refs, RunNotes notes) {
        Map<String, CoachTool> available =
                request.tools().stream().collect(Collectors.toMap(CoachTool::name, tool -> tool));
        List<BetaContentBlockParam> results = new ArrayList<>();
        for (BetaContentBlock block : message.content()) {
            Optional<BetaToolUseBlock> use = block.toolUse();
            if (use.isEmpty()) {
                continue;
            }
            BetaToolUseBlock call = use.get();
            CoachTool tool = available.get(call.name());
            ToolResult result;
            if (tool == null) {
                result = ToolResult.error(json.createObjectNode().put("error", "There's no tool called that."));
            } else {
                Optional<JsonNode> input = input(call._input());
                result = input.isEmpty()
                        ? ToolResult.error(json.createObjectNode().put("error", "The input wasn't valid JSON."))
                        : toolbox.execute(
                                tool,
                                new ToolCall(
                                        request.userId(),
                                        request.settings().task(),
                                        input.get(),
                                        request.today(),
                                        request.zone(),
                                        request.outputId(),
                                        notes),
                                refs);
            }
            BetaToolResultBlockParam.Builder answer =
                    BetaToolResultBlockParam.builder().toolUseId(call.id()).isError(result.error());
            if (result.images().isEmpty()) {
                answer.content(json.writeValueAsString(result.content()));
            } else {
                // Pictures go with the result, each after its caption; nothing of them is stored.
                List<BetaToolResultBlockParam.Content.Block> blocks = new ArrayList<>();
                blocks.add(BetaToolResultBlockParam.Content.Block.ofText(json.writeValueAsString(result.content())));
                for (ToolResult.Image image : result.images()) {
                    blocks.add(BetaToolResultBlockParam.Content.Block.ofText(image.caption()));
                    blocks.add(BetaToolResultBlockParam.Content.Block.ofImage(
                            com.anthropic.models.beta.messages.BetaBase64ImageSource.builder()
                                    .data(image.base64Png())
                                    .mediaType(
                                            com.anthropic.models.beta.messages.BetaBase64ImageSource.MediaType
                                                    .IMAGE_PNG)
                                    .build()));
                }
                answer.contentOfBlocks(blocks);
            }
            results.add(BetaContentBlockParam.ofToolResult(answer.build()));
        }
        return results;
    }

    private Optional<JsonNode> input(JsonValue raw) {
        try {
            JsonNode node = json.readTree(ObjectMappers.jsonMapper().writeValueAsString(raw));
            return node != null && node.isObject() ? Optional.of(node) : Optional.empty();
        } catch (JacksonException | com.fasterxml.jackson.core.JsonProcessingException e) {
            return Optional.empty();
        }
    }

    static String correction(List<String> problems) {
        return "Before this goes to the user, fix the following and send the whole answer again, with nothing"
                + " before or after it:\n- " + String.join("\n- ", problems);
    }

    static String text(BetaMessage message) {
        return message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(BetaTextBlock::text)
                .collect(Collectors.joining())
                .strip();
    }

    private static String modelOf(BetaMessage message) {
        return message.model().asString();
    }

    private static TokenUsage tokens(BetaUsage usage) {
        return new TokenUsage(
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L),
                usage.cacheCreationInputTokens().orElse(0L));
    }

    private static BetaOutputConfig.Effort effort(CoachTaskSettings.Effort effort) {
        return switch (effort) {
            case LOW -> BetaOutputConfig.Effort.LOW;
            case MEDIUM -> BetaOutputConfig.Effort.MEDIUM;
            case HIGH -> BetaOutputConfig.Effort.HIGH;
            case XHIGH -> BetaOutputConfig.Effort.XHIGH;
            case MAX -> BetaOutputConfig.Effort.MAX;
        };
    }

    @SuppressWarnings("unchecked")
    static BetaTool toBetaTool(CoachTool tool) {
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.getOrDefault("properties", Map.of());
        List<String> required = (List<String>) schema.getOrDefault("required", List.of());
        BetaTool.InputSchema.Properties.Builder props = BetaTool.InputSchema.Properties.builder();
        properties.forEach((name, property) -> props.putAdditionalProperty(name, JsonValue.from(property)));
        return BetaTool.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(BetaTool.InputSchema.builder()
                        .properties(props.build())
                        .required(required)
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }
}
