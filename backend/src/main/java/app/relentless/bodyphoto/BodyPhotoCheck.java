package app.relentless.bodyphoto;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoProblem;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ImageBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claude looks at a processed photo before it's saved, for what the measuring can't tell: loose
 * clothing, a stance unlike the outline, the wrong pose (FR-PHOTO-03). Only the processed image is
 * sent: grey, the background and everything above the neck removed. The original never leaves the
 * server (Simon's decision, 30 Nov 2026).
 *
 * <p>It runs under the {@code body_photo_check} task's settings (FR-AI-01), after the AI-processing
 * consent and the budget check, with the call in the usage ledger. When it's off, paused or fails,
 * the photo is simply not checked: a check is advice, never a reason to lose a photo.
 */
@Component
class BodyPhotoCheck {

    static final String TASK = "body_photo_check";

    /** What Claude may name; anything else is dropped. */
    static final Set<String> CODES =
            Set.of("LOOSE_CLOTHING", "STANCE", "WRONG_POSE", "CAMERA_ANGLE", "LIGHTING", "OTHER");

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoCheck.class);

    static final String SYSTEM = """
            You check body progress photos before they're saved, so that photos of the same pose can be \
            compared over months to track changes in body shape. You see a processed image: the body \
            only, in grey, with the background and everything above the neck removed, turned upright \
            and scaled to a standard frame. The measurements are made separately from the outline, so \
            judge only whether this photo is fit to compare with others of the same pose.

            Name a problem only when it would change the outline or hide the body's shape:
            - LOOSE_CLOTHING: loose or baggy clothes hide the outline at the waist, hips, chest or thighs.
            - STANCE: arms not held a little away from the body, feet not about hip-width apart, \
            leaning, twisting, or a flexed or sucked-in pose.
            - WRONG_POSE: it isn't the pose stated (front, side or back).
            - CAMERA_ANGLE: the camera looks well above or below waist height, or tilted towards or \
            away from the body, so proportions are distorted.
            - LIGHTING: harsh light or deep shadow that hides the outline or the body's shape.
            - OTHER: anything else that makes it unfit to compare, such as an object in front of the body.

            Say nothing about the body itself: not its size, shape, weight or attractiveness. Advice is \
            one short sentence the person can act on when retaking it. An empty list means it's fine.""";

    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ConsentService consents;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    BodyPhotoCheck(
            AiGateway gateway,
            AiSettingsService settings,
            ConsentService consents,
            ObjectProvider<BudgetGuard> budget,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.gateway = gateway;
        this.settings = settings;
        this.consents = consents;
        this.budget = budget;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /** Claude's problems with the photo, or empty when it wasn't checked. */
    Optional<List<BodyPhotoProblem>> check(UUID userId, byte[] png, BodyPose pose) {
        TaskSettings task = bound(userId, () -> settings.settings(userId, TASK));
        if (task == null
                || !task.enabled()
                || !bound(userId, () -> consents.isCurrent(userId, ConsentKind.AI_PROCESSING))) {
            return Optional.empty();
        }
        try {
            budget.ifAvailable(guard -> guard.check(userId));
        } catch (ErrorResponseException e) {
            log.info("Body photo check skipped: AI is paused");
            return Optional.empty();
        }
        List<ContentBlockParam> blocks = List.of(
                ContentBlockParam.ofText(TextBlockParam.builder()
                        .text("The pose stated is " + BodyPhotoService.label(pose) + ".")
                        .build()),
                ContentBlockParam.ofImage(ImageBlockParam.builder()
                        .source(Base64ImageSource.builder()
                                .data(BodyPhotoCoachTools.onWhite(png))
                                .mediaType(Base64ImageSource.MediaType.IMAGE_PNG)
                                .build())
                        .build()));
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .system(SYSTEM)
                .addMessage(MessageParam.ofUserOfContentBlockParams(blocks))
                .outputConfig(Verdict.class)
                .build()
                .rawParams();
        MessageCreateParams params = structured.toBuilder()
                .outputConfig(structured.outputConfig().orElseThrow().toBuilder()
                        .effort(OutputConfig.Effort.of(task.effort()))
                        .build())
                .build();
        Message reply;
        long started = System.nanoTime();
        try {
            reply = gateway.create(new AiCall(userId, task.task()), params, Duration.ofSeconds(task.timeoutSeconds()));
        } catch (AnthropicException | IllegalStateException e) {
            log.warn("Body photo check failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
        StopReason stopped = reply.stopReason().orElse(StopReason.END_TURN);
        bound(userId, () -> {
            ledger.record(new UsageRecord(
                    userId,
                    TASK,
                    PersonalAi.recordedModel(task.model(), reply),
                    null,
                    reply.usage().inputTokens(),
                    reply.usage().outputTokens(),
                    reply.usage().cacheReadInputTokens().orElse(0L),
                    reply.usage().cacheCreationInputTokens().orElse(0L),
                    (System.nanoTime() - started) / 1_000_000,
                    false,
                    0,
                    stopped.equals(StopReason.END_TURN) ? null : stopped.asString()));
            return null;
        });
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Body photo check stopped early: {}", stopped.asString());
            return Optional.empty();
        }
        String text = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        Verdict verdict;
        try {
            verdict = json.readValue(text, Verdict.class);
        } catch (JacksonException e) {
            log.warn("Body photo check wasn't the JSON asked for");
            return Optional.empty();
        }
        List<BodyPhotoProblem> problems = new ArrayList<>();
        if (verdict != null && verdict.problems() != null) {
            for (Finding f : verdict.problems()) {
                if (f != null && f.code() != null && CODES.contains(f.code()) && f.advice() != null) {
                    String advice = f.advice().strip();
                    problems.add(
                            new BodyPhotoProblem(f.code(), advice.length() > 200 ? advice.substring(0, 200) : advice));
                }
            }
        }
        return Optional.of(List.copyOf(problems));
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    record Verdict(
            @JsonPropertyDescription("What makes the photo unfit to compare; empty when it's fine")
            List<Finding> problems) {}

    record Finding(
            @JsonPropertyDescription("One of LOOSE_CLOTHING, STANCE, WRONG_POSE, CAMERA_ANGLE, LIGHTING, OTHER")
            String code,

            @JsonPropertyDescription("One short sentence on what to do differently when retaking it")
            String advice) {}
}
