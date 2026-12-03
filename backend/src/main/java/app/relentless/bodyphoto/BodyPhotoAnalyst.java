package app.relentless.bodyphoto;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.bodyphoto.BodyPhotoService.NearbyMeasurement;
import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoChange;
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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claude reads fat and muscle from processed body photos (FR-PHOTO-12): two photos of the same pose,
 * earlier and later, or one on its own. Only the processed images are sent: grey, the background and
 * everything above the neck removed. The originals never leave the server.
 *
 * <p>It runs under the {@code body_photo_analysis} task's settings (FR-AI-01), after the AI-processing
 * consent and the budget check, with the call in the usage ledger. Claude only judges what it sees;
 * the server caps its confidence by the photos' quality and works out kilograms itself.
 */
@Component
class BodyPhotoAnalyst {

    static final String TASK = "body_photo_analysis";

    /**
     * The prompt and reading's version. Raise it when either changes, so kept readings are made again
     * (it's part of the fingerprint).
     */
    static final int VERSION = 1;

    /** The regions, top to bottom, as the API names them. */
    static final List<String> REGIONS = List.of("shoulders", "chest", "arms", "back", "waist", "hips", "legs");

    static final Set<String> CHANGES = Set.of("LESS", "SAME", "MORE", "UNKNOWN");
    static final Set<String> DEFINITIONS = Set.of("LOW", "SOME", "CLEAR", "SHARP", "UNKNOWN");
    static final Set<String> VERDICTS = Set.of(
            "FAT_LOSS",
            "MUSCLE_GAIN",
            "RECOMPOSITION",
            "FAT_GAIN",
            "MUSCLE_LOSS",
            "FAT_AND_MUSCLE_LOSS",
            "FAT_AND_MUSCLE_GAIN",
            "NO_CLEAR_CHANGE");
    static final Set<String> LIMITS = Set.of("CLOTHING", "LIGHTING", "STANCE", "CAMERA_ANGLE", "PUMP_OR_FLEX", "OTHER");

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoAnalyst.class);

    static final String SYSTEM = """
            You read body composition from body progress photos, so a person can see whether they're \
            losing fat, gaining muscle, or both, over months. You see processed images: the body only, \
            in grey on white, with the background and everything above the neck removed, turned upright \
            and scaled so the shoulders-to-ankles distance is the same in every image. Light and shadow \
            are kept, so muscle definition and where fat sits show as shading and outline.

            Usually you get two photos of the same pose, an earlier (A) and a later (B). Compare them \
            region by region. Measured figures come with them: widths (front, back) or depths (side) at \
            fixed levels as a share of the body's height, with ±, and the measured change between the \
            two, which is "real" only when it's beyond the uncertainty. Weight, waist and other tape \
            readings logged near each photo's day come too, when there are any. Use them all together: \
            a smaller waist with steady weight points to recomposition; weight down with the waist and \
            hips down points to fat loss; weight up with the waist steady and the shoulders, chest or \
            arms fuller points to muscle gain. When the signals disagree, say so in the summary.

            For each region (shoulders, chest, arms, back, waist meaning the abs, belly and flanks, hips \
            meaning the hips and glutes, legs), give:
            - visible: whether this pose shows it well enough to judge (the back isn't visible on a \
            front photo; the abs aren't on a back photo).
            - fat: LESS, SAME or MORE fat in B than in A; UNKNOWN when you can't tell.
            - muscle: LESS, SAME or MORE muscle size in B than in A; UNKNOWN when you can't tell.
            - definition: how defined the region is in B: LOW, SOME, CLEAR or SHARP.
            - confidence: 0 to 1, how sure you are of this region's reading.
            - note: one short sentence on what you see, in plain words, such as "The lower abs are \
            flatter and the flanks have narrowed."
            With one photo only, judge B on its own: fat and muscle are UNKNOWN, and give the \
            definition.

            Give a body-fat range for each photo (low and high, in percent, at least 3 points wide), \
            with your confidence. Grey silhouettes without a face are hard to read: widen the range \
            rather than pretend. Use sex, age and height when given. With one photo, give B's range \
            for both.

            Give a verdict for the change from A to B: FAT_LOSS, MUSCLE_GAIN, RECOMPOSITION (fat down \
            and muscle up), FAT_GAIN, MUSCLE_LOSS, FAT_AND_MUSCLE_LOSS, FAT_AND_MUSCLE_GAIN or \
            NO_CLEAR_CHANGE, with a confidence from 0 to 1 and a summary of two or three sentences \
            saying what changed and why you think so. A few days apart, or within the figures' ±, is \
            usually NO_CLEAR_CHANGE. With one photo, the verdict is NO_CLEAR_CHANGE and the summary \
            describes B.

            List in limits what made the reading less certain: CLOTHING, LIGHTING, STANCE, CAMERA_ANGLE, \
            PUMP_OR_FLEX (a flexed, pumped or sucked-in look in one photo and not the other), OTHER.

            Be honest and neutral. Describe fat and muscle only: never attractiveness, and nothing \
            about skin, marks or anything else in the image. Confidence must fall when the photos are \
            unclear, half turned, far apart in stance or light, or the change is small.""";

    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ConsentService consents;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    BodyPhotoAnalyst(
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

    /** Why there's no reading, or that there is one. */
    enum Status {
        READY,
        /** The task is turned off in AI settings. */
        OFF,
        /** The AI-processing consent isn't current. */
        NO_AI_CONSENT,
        /** AI is paused for the month's budget. */
        PAUSED,
        /** The call failed or its answer couldn't be read; trying again may work. */
        FAILED
    }

    /** A photo as Claude is given it. */
    record Photo(LocalDate on, byte[] png, BodyFigures figures, List<NearbyMeasurement> nearby) {}

    /**
     * Everything one reading is made from.
     *
     * @param earlier null to read {@code later} on its own
     */
    record Input(
            BodyPose pose,
            @Nullable Photo earlier,
            Photo later,
            List<BodyPhotoChange> changes,
            @Nullable String sex,
            @Nullable Integer age,
            @Nullable Double heightCm) {}

    record Outcome(
            Status status,
            @Nullable Reading reading,
            @Nullable String model) {
        static Outcome not(Status status) {
            return new Outcome(status, null, null);
        }
    }

    /** Whether a reading could be made now, without making one. */
    Status available(UUID userId) {
        TaskSettings task = bound(userId, () -> settings.settings(userId, TASK));
        if (task == null || !task.enabled()) {
            return Status.OFF;
        }
        if (!bound(userId, () -> consents.isCurrent(userId, ConsentKind.AI_PROCESSING))) {
            return Status.NO_AI_CONSENT;
        }
        return Status.READY;
    }

    Outcome read(UUID userId, Input input) {
        Status available = available(userId);
        if (available != Status.READY) {
            return Outcome.not(available);
        }
        TaskSettings task = bound(userId, () -> settings.settings(userId, TASK));
        try {
            budget.ifAvailable(guard -> guard.check(userId));
        } catch (ErrorResponseException e) {
            log.info("Body photo analysis skipped: AI is paused");
            return Outcome.not(Status.PAUSED);
        }
        List<ContentBlockParam> blocks = new ArrayList<>();
        blocks.add(text(describe(input)));
        Photo earlierPhoto = input.earlier();
        if (earlierPhoto != null) {
            blocks.add(text("Photo A, earlier (" + earlierPhoto.on() + "):"));
            blocks.add(image(earlierPhoto.png()));
            blocks.add(text("Photo B, later (" + input.later().on() + "):"));
        } else {
            blocks.add(text("Photo B, on its own (" + input.later().on() + "):"));
        }
        blocks.add(image(input.later().png()));
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .system(SYSTEM)
                .addMessage(MessageParam.ofUserOfContentBlockParams(blocks))
                .outputConfig(Reading.class)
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
            log.warn("Body photo analysis failed: {}", e.getClass().getSimpleName());
            return Outcome.not(Status.FAILED);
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
            log.warn("Body photo analysis stopped early: {}", stopped.asString());
            return Outcome.not(Status.FAILED);
        }
        String answer = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        Reading reading;
        try {
            reading = json.readValue(answer, Reading.class);
        } catch (JacksonException e) {
            log.warn("Body photo analysis wasn't the JSON asked for");
            return Outcome.not(Status.FAILED);
        }
        if (reading == null) {
            return Outcome.not(Status.FAILED);
        }
        return new Outcome(Status.READY, clean(reading, input.earlier() == null), task.model());
    }

    /** The figures, changes and readings beside the images, as text. Never the person's name. */
    static String describe(Input input) {
        StringBuilder out = new StringBuilder();
        out.append("Pose: ").append(BodyPhotoService.label(input.pose())).append(".\n");
        List<String> person = new ArrayList<>();
        String sex = input.sex();
        Integer age = input.age();
        Double heightCm = input.heightCm();
        if (sex != null) {
            person.add(sex.toLowerCase(Locale.ROOT));
        }
        if (age != null) {
            person.add(age + " years old");
        }
        if (heightCm != null) {
            person.add(Math.round(heightCm) + " cm tall");
        }
        if (!person.isEmpty()) {
            out.append("Person: ").append(String.join(", ", person)).append(".\n");
        }
        Photo earlier = input.earlier();
        if (earlier != null) {
            long days = ChronoUnit.DAYS.between(earlier.on(), input.later().on());
            out.append("Days between A and B: ").append(days).append(".\n\n");
            describe(out, "A (earlier)", earlier);
        }
        describe(out, earlier != null ? "B (later)" : "B", input.later());
        if (earlier != null) {
            out.append("Measured change from A to B:\n");
            if (input.changes().isEmpty()) {
                out.append("- none measured\n");
            }
            for (BodyPhotoChange c : input.changes()) {
                out.append(String.format(
                        Locale.ROOT,
                        "- %s: %+.1f %% ± %.1f (%s)%n",
                        c.level(),
                        c.percent(),
                        c.plusMinus(),
                        c.real() ? "real" : "within the uncertainty"));
            }
        }
        return out.toString();
    }

    private static void describe(StringBuilder out, String name, Photo photo) {
        BodyFigures f = photo.figures();
        out.append("Photo ").append(name).append(", ").append(photo.on()).append(":\n");
        Double pose = f.poseConfidence();
        if (pose != null && pose < 0.99) {
            out.append(String.format(Locale.ROOT, "- pose confidence %.2f (partly turned)%n", pose));
        }
        if (Boolean.TRUE.equals(f.heightEstimated())) {
            out.append("- the head or feet were out of frame\n");
        }
        String measure = f.pose() == BodyPose.SIDE ? "depth" : "width";
        for (String level : BodyFigures.Level.NAMES) {
            BodyFigures.Level l = f.levels().get(level);
            if (l == null) {
                continue;
            }
            if (l.ratio() == null) {
                out.append("- ")
                        .append(level)
                        .append(": not measured (")
                        .append(l.excluded())
                        .append(")\n");
            } else {
                out.append(String.format(
                        Locale.ROOT, "- %s %s: %.4f ± %.4f of height%n", level, measure, l.ratio(), l.plusMinus()));
            }
        }
        for (NearbyMeasurement m : photo.nearby()) {
            out.append(String.format(
                    Locale.ROOT,
                    "- logged %s: %s %s, %s%n",
                    m.type(),
                    m.value().stripTrailingZeros().toPlainString(),
                    m.unit() == null ? "" : m.unit(),
                    m.daysAway() == 0 ? "same day" : m.daysAway() + " days away"));
        }
        out.append('\n');
    }

    /** Drops anything outside the schema's words and ranges, so the app only sees what it knows. */
    static Reading clean(Reading raw, boolean single) {
        Map<String, Region> regions = new LinkedHashMap<>();
        if (raw.regions() != null) {
            for (Region r : raw.regions()) {
                if (r == null || r.region() == null) {
                    continue;
                }
                String name = r.region().strip().toLowerCase(Locale.ROOT);
                if (!REGIONS.contains(name) || regions.containsKey(name)) {
                    continue;
                }
                String fat = single ? "UNKNOWN" : word(r.fat(), CHANGES, "UNKNOWN");
                String muscle = single ? "UNKNOWN" : word(r.muscle(), CHANGES, "UNKNOWN");
                regions.put(
                        name,
                        new Region(
                                name,
                                r.visible(),
                                r.visible() ? fat : "UNKNOWN",
                                r.visible() ? muscle : "UNKNOWN",
                                r.visible() ? word(r.definition(), DEFINITIONS, "UNKNOWN") : "UNKNOWN",
                                r.visible() ? unit(r.confidence()) : 0,
                                trim(r.note())));
            }
        }
        List<Region> ordered = new ArrayList<>();
        for (String name : REGIONS) {
            Region r = regions.get(name);
            ordered.add(r != null ? r : new Region(name, false, "UNKNOWN", "UNKNOWN", "UNKNOWN", 0, ""));
        }
        BodyFat later = bodyFat(raw.laterBodyFat());
        BodyFat earlier = single ? later : bodyFat(raw.earlierBodyFat());
        List<String> limits = raw.limits() == null
                ? List.of()
                : raw.limits().stream()
                        .filter(l -> l != null && LIMITS.contains(l.strip().toUpperCase(Locale.ROOT)))
                        .map(l -> l.strip().toUpperCase(Locale.ROOT))
                        .distinct()
                        .toList();
        return new Reading(
                ordered,
                earlier,
                later,
                single ? "NO_CLEAR_CHANGE" : word(raw.verdict(), VERDICTS, "NO_CLEAR_CHANGE"),
                single ? 0 : unit(raw.verdictConfidence()),
                trim(raw.summary(), 600),
                limits);
    }

    private static BodyFat bodyFat(@Nullable BodyFat raw) {
        if (raw == null || raw.high() <= 0) {
            return null;
        }
        double low = Math.clamp(Math.min(raw.low(), raw.high()), 3, 60);
        double high = Math.clamp(Math.max(raw.low(), raw.high()), 3, 60);
        if (high - low < 2) {
            double mid = (low + high) / 2;
            low = Math.max(3, mid - 1);
            high = Math.min(60, mid + 1);
        }
        return new BodyFat(round1(low), round1(high), unit(raw.confidence()));
    }

    private static String word(@Nullable String value, Set<String> allowed, String otherwise) {
        if (value == null) {
            return otherwise;
        }
        String w = value.strip().toUpperCase(Locale.ROOT);
        return allowed.contains(w) ? w : otherwise;
    }

    private static double unit(double v) {
        return Double.isNaN(v) ? 0 : round2(Math.clamp(v, 0, 1));
    }

    private static String trim(@Nullable String s) {
        return trim(s, 200);
    }

    private static String trim(@Nullable String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static ContentBlockParam text(String text) {
        return ContentBlockParam.ofText(TextBlockParam.builder().text(text).build());
    }

    private static ContentBlockParam image(byte[] png) {
        return ContentBlockParam.ofImage(ImageBlockParam.builder()
                .source(Base64ImageSource.builder()
                        .data(BodyPhotoCoachTools.onWhite(png))
                        .mediaType(Base64ImageSource.MediaType.IMAGE_PNG)
                        .build())
                .build());
    }

    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    /** Claude's reading, as asked for and as kept (encrypted). */
    record Reading(
            @JsonPropertyDescription("One entry for each region: shoulders, chest, arms, back, waist, hips, legs")
            List<Region> regions,

            @JsonPropertyDescription("Photo A's body-fat range; B's again when there's only one photo")
            BodyFat earlierBodyFat,

            @JsonPropertyDescription("Photo B's body-fat range")
            BodyFat laterBodyFat,

            @JsonPropertyDescription("FAT_LOSS, MUSCLE_GAIN, RECOMPOSITION, FAT_GAIN, MUSCLE_LOSS, FAT_AND_MUSCLE_LOSS,"
                    + " FAT_AND_MUSCLE_GAIN or NO_CLEAR_CHANGE")
            String verdict,

            @JsonPropertyDescription("0 to 1: how sure you are of the verdict")
            double verdictConfidence,

            @JsonPropertyDescription("Two or three sentences: what changed and why you think so")
            String summary,

            @JsonPropertyDescription(
                    "What made it less certain: CLOTHING, LIGHTING, STANCE, CAMERA_ANGLE," + " PUMP_OR_FLEX, OTHER")
            List<String> limits) {}

    record Region(
            @JsonPropertyDescription("shoulders, chest, arms, back, waist, hips or legs")
            String region,

            @JsonPropertyDescription("Whether this pose shows it well enough to judge")
            boolean visible,

            @JsonPropertyDescription("LESS, SAME, MORE or UNKNOWN fat in B than in A")
            String fat,

            @JsonPropertyDescription("LESS, SAME, MORE or UNKNOWN muscle size in B than in A")
            String muscle,

            @JsonPropertyDescription("Definition in B: LOW, SOME, CLEAR, SHARP or UNKNOWN")
            String definition,

            @JsonPropertyDescription("0 to 1: how sure you are of this region")
            double confidence,

            @JsonPropertyDescription("One short sentence on what you see")
            String note) {}

    record BodyFat(
            @JsonPropertyDescription("Low end, percent") double low,
            @JsonPropertyDescription("High end, percent") double high,

            @JsonPropertyDescription("0 to 1: how sure you are")
            double confidence) {}
}
