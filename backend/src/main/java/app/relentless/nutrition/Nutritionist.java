package app.relentless.nutrition;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.ContextSource;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.TurnWords;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.library.FoodEstimates;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.settings.SettingsService;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The nutritionist (FR-FOOD-01): estimates what each food or drink the person had contains, the way
 * their original coach's "AI Nutritionist" step did. The assistant (or the photo task) works out
 * what was eaten and how much; this task, on a stronger model, estimates protein, carbohydrate,
 * fat, sugar, fibre and alcohol for the amount, given the person's own words, today's log so far
 * and their Nutrition, Logging style, Health &amp; medical and Profile sections. Calories then
 * follow from the macros ({@link FoodEnergy}), worked out by the app.
 *
 * <p>Like that step, it estimates only what the person's latest words describe: an item that isn't
 * in them, and is already in today's log from an earlier message, is marked as logged already, so
 * a weight logged after a coffee doesn't log the coffee again.
 *
 * <p>It runs under the {@code nutritionist} task's settings (FR-AI-01), outside any transaction,
 * after the AI-processing consent and the budget check (FR-SET-04), with each call in the usage
 * ledger (§6.8). Nothing about the food goes in the logs.
 */
@Component
public class Nutritionist {

    /** The AI task the estimates belong to. */
    public static final String TASK = "nutritionist";

    /** The most items estimated at once. */
    static final int MAX_ITEMS = 30;

    /** The largest amount of any one macronutrient taken for an item, in grams; above is a bad answer. */
    static final double MAX_GRAMS = 2000;

    /** The most standard drinks taken for an item. */
    static final double MAX_DRINKS = 40;

    private static final Logger log = LoggerFactory.getLogger(Nutritionist.class);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("en-AU"));

    static final String FAILED = "The nutritionist couldn't estimate that just now, so nothing was logged. Tell the"
            + " person, and suggest they send it again in a moment.";

    static final String SYSTEM = """
            You're the person's nutritionist. Their coach has worked out what they ate or drank from \
            their message, as a list of items with amounts. For each item, estimate what the amount \
            they actually had contains, for their food log and their daily energy balance.

            For each item give protein, carbohydrate, fat, sugar and fibre in grams, and alcohol in \
            standard drinks (one standard drink is {grams} g of alcohol). Carbohydrate is available \
            carbohydrate, not counting fibre, as on Australian and New Zealand labels; sugar is part \
            of it. Don't give calories: the app works them out from these, so get the macros right.

            Work from the person's own words, which are more exact than the coach's list: the brand, \
            the size, how it was cooked, what was left over, what they shared. When they list raw \
            ingredients for a dish, estimate the dish as eaten. Use realistic values for the portion \
            as described, typical of the food where they live. Don't round to flatter or to punish.

            Their context sections are their own rules: where they give how they make things, their \
            usual brands, or rules for estimating, follow them. Today's log shows what they've \
            already had; keep estimates for the same food consistent with it.

            Give each item a confidence from 0 to 1, and list the assumptions that change the \
            estimate, such as the portion, the cooking fat or the milk, in a few words each.""";

    static final String ONLY_WHAT_THEY_SAID = """

            Estimate only what their latest words describe. If an item isn't in those words at all, \
            and today's log already has it from an earlier message, it was added again by mistake: \
            set alreadyLogged and give zeros. Something they say they had again ("another latte", \
            "a second one") is new, and so is anything in their words.""";

    private final ContextSource context;
    private final EntryService entries;
    private final SettingsService userSettings;
    private final TurnWords turnWords;
    private final ConsentService consents;
    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    Nutritionist(
            ContextSource context,
            EntryService entries,
            SettingsService userSettings,
            TurnWords turnWords,
            ConsentService consents,
            AiGateway gateway,
            AiSettingsService settings,
            ObjectProvider<BudgetGuard> budget,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.context = context;
        this.entries = entries;
        this.userSettings = userSettings;
        this.turnWords = turnWords;
        this.consents = consents;
        this.gateway = gateway;
        this.settings = settings;
        this.budget = budget;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /**
     * One food or drink to estimate, as the coach read it.
     *
     * @param food the food itself, without the amount
     * @param description what it is and how much, as the person would say it
     */
    public record Item(
            String food,
            String description,
            BigDecimal quantity,
            String unit,
            String mealSlot,
            List<String> assumptions) {}

    /**
     * The estimate for an item, for the amount had.
     *
     * @param alreadyLogged it wasn't in the person's latest words and is in today's log already
     */
    public record Estimate(
            boolean alreadyLogged,
            FoodEstimates.Nutrients nutrients,
            BigDecimal kcal,
            BigDecimal confidence,
            List<String> assumptions) {}

    /** The estimates, in the order of the items, and the model that made them. */
    public record Result(String model, List<Estimate> estimates) {}

    /**
     * Whether the person has the nutritionist on (FR-AI-01). With it off, the coach gives the
     * numbers itself. Call inside a transaction bound to the user.
     */
    public boolean isOn(UUID userId) {
        TaskSettings task = settings.settings(userId, TASK);
        return task != null && task.enabled();
    }

    /** Grams of alcohol in one standard drink, from the person's settings. Call inside a bound transaction. */
    public BigDecimal gramsPerDrink(UUID userId) {
        return userSettings.value(userId, FoodEnergy.GRAMS_PER_DRINK).decimalValue();
    }

    /** Calories for nutrients, with the person's grams per standard drink. */
    public static BigDecimal kcal(FoodEstimates.Nutrients n, BigDecimal gramsPerDrink) {
        return FoodEnergy.kcal(n.proteinG(), n.carbsG(), n.fatG(), n.fibreG(), n.alcoholStd(), gramsPerDrink);
    }

    /**
     * Estimates the items. Called outside any transaction.
     *
     * @param conversationId the conversation the person said it in, for their exact words; null for none
     * @param day the day the food is logged on, for today's log so far
     * @param mayLeaveOut whether an item missing from the person's latest words may be marked as
     *     logged already: true for typed and spoken logs, false for photos, whose items come from
     *     the photos rather than the words
     * @param correcting for a correction, the entry as it was; null otherwise
     * @throws ErrorResponseException when it can't be estimated now, with a detail for Claude
     */
    public Result estimate(
            UUID userId, UUID conversationId, LocalDate day, List<Item> items, boolean mayLeaveOut, String correcting) {
        if (items.isEmpty() || items.size() > MAX_ITEMS) {
            throw Problems.badRequest("Give between 1 and " + MAX_ITEMS + " items.");
        }
        TaskSettings task = inTransaction(userId, () -> settings.settings(userId, TASK));
        if (!inTransaction(userId, () -> consents.isCurrent(userId, ConsentKind.AI_PROCESSING))) {
            throw Problems.of(HttpStatus.FORBIDDEN, "AI processing isn't consented to, so nothing was estimated.");
        }
        budget.ifAvailable(guard -> guard.check(userId));
        BigDecimal gramsPerDrink = inTransaction(userId, () -> gramsPerDrink(userId));
        String said = conversationId == null ? "" : turnWords.saidThisTurn(userId, conversationId);
        boolean leaveOut = mayLeaveOut && !said.isBlank();
        String prompt = inTransaction(userId, () -> prompt(userId, said, task, day, items, correcting));
        String system = SYSTEM.replace("{grams}", plain(gramsPerDrink)) + (leaveOut ? ONLY_WHAT_THEY_SAID : "");

        Optional<List<ItemAnswer>> answer =
                ask(userId, conversationId, task, task.model(), false, system, prompt, items.size());
        String model = task.model();
        if (answer.isEmpty() && task.escalation() != null) {
            model = task.escalation();
            answer = ask(userId, conversationId, task, model, true, system, prompt, items.size());
        }
        if (answer.isEmpty()) {
            throw Problems.of(HttpStatus.SERVICE_UNAVAILABLE, FAILED);
        }
        List<Estimate> out = new ArrayList<>();
        for (ItemAnswer a : answer.get()) {
            boolean skip = leaveOut && a.alreadyLogged();
            FoodEstimates.Nutrients n = skip
                    ? new FoodEstimates.Nutrients(
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO)
                    : new FoodEstimates.Nutrients(
                            grams(a.proteinG()),
                            grams(a.carbsG()),
                            grams(a.fatG()),
                            grams(a.sugarG()),
                            grams(a.fibreG()),
                            BigDecimal.valueOf(a.alcoholStd()).setScale(2, RoundingMode.HALF_EVEN));
            out.add(new Estimate(
                    skip,
                    n,
                    kcal(n, gramsPerDrink),
                    BigDecimal.valueOf(Math.clamp(a.confidence(), 0.0, 1.0)).setScale(2, RoundingMode.HALF_EVEN),
                    assumptions(a.assumptions())));
        }
        return new Result(model, out);
    }

    /** One call to the model; empty when its answer can't be used. */
    private Optional<List<ItemAnswer>> ask(
            UUID userId,
            UUID conversationId,
            TaskSettings task,
            String model,
            boolean escalated,
            String system,
            String prompt,
            int count) {
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(model)
                .maxTokens(task.maxOutputTokens())
                .system(system)
                .addUserMessage(prompt)
                .outputConfig(Answer.class)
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
            log.warn("Nutritionist failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
        StopReason stopped = reply.stopReason().orElse(StopReason.END_TURN);
        inTransaction(userId, () -> {
            ledger.record(new UsageRecord(
                    userId,
                    TASK,
                    PersonalAi.recordedModel(model, reply),
                    conversationId,
                    reply.usage().inputTokens(),
                    reply.usage().outputTokens(),
                    reply.usage().cacheReadInputTokens().orElse(0L),
                    reply.usage().cacheCreationInputTokens().orElse(0L),
                    (System.nanoTime() - started) / 1_000_000,
                    escalated,
                    0,
                    stopped.equals(StopReason.END_TURN) ? null : stopped.asString()));
            return null;
        });
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Nutritionist stopped early: {}", stopped.asString());
            return Optional.empty();
        }
        String text = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        Answer answer;
        try {
            answer = json.readValue(text, Answer.class);
        } catch (JacksonException e) {
            log.warn("Nutritionist's answer wasn't the JSON asked for");
            return Optional.empty();
        }
        if (answer == null || answer.items() == null || answer.items().size() != count) {
            log.warn("Nutritionist's answer had the wrong number of items");
            return Optional.empty();
        }
        ItemAnswer[] ordered = new ItemAnswer[count];
        for (ItemAnswer a : answer.items()) {
            int at = a.item() - 1;
            if (at < 0 || at >= count || ordered[at] != null || !inRange(a)) {
                log.warn("Nutritionist's answer was out of range");
                return Optional.empty();
            }
            ordered[at] = a;
        }
        return Optional.of(List.of(ordered));
    }

    private static boolean inRange(ItemAnswer a) {
        for (double g : new double[] {a.proteinG(), a.carbsG(), a.fatG(), a.sugarG(), a.fibreG()}) {
            if (!(g >= 0 && g <= MAX_GRAMS)) {
                return false;
            }
        }
        return a.alcoholStd() >= 0 && a.alcoholStd() <= MAX_DRINKS;
    }

    /** What the nutritionist is told: their context, today's log, their words and the items. */
    String prompt(UUID userId, String said, TaskSettings task, LocalDate day, List<Item> items, String correcting) {
        StringBuilder out = new StringBuilder();
        List<ContextSource.ContextBlock> sections = context.sectionsFor(userId, TASK, task.contextScope(), day);
        if (!sections.isEmpty()) {
            out.append("<context>\n");
            for (ContextSource.ContextBlock block : sections) {
                out.append("## ")
                        .append(escape(block.title()))
                        .append('\n')
                        .append(escape(block.bodyMd().strip()))
                        .append("\n\n");
            }
            out.append("</context>\n\n");
        }
        out.append("<todays_log date=\"").append(day).append("\">\n");
        List<EntriesApi.Entry> logged = entries.entriesBound(userId, day, day, Set.of(EntryKind.FOOD), false);
        if (logged.isEmpty()) {
            out.append("Nothing logged yet.\n");
        }
        for (EntriesApi.Entry e : logged) {
            EntriesApi.FoodFields f = e.food();
            out.append("- ");
            if (e.time() != null) {
                out.append(TIME.format(e.time())).append(", ");
            }
            if (f != null && f.mealSlot() != null) {
                out.append(f.mealSlot().name().toLowerCase(Locale.ROOT)).append(": ");
            }
            out.append(escape(e.description()));
            if (f != null) {
                out.append(" (protein ")
                        .append(plain(f.proteinG()))
                        .append(" g, carbs ")
                        .append(plain(f.carbsG()))
                        .append(" g, fat ")
                        .append(plain(f.fatG()))
                        .append(" g, sugar ")
                        .append(plain(f.sugarG()))
                        .append(" g, fibre ")
                        .append(plain(f.fibreG()))
                        .append(" g, alcohol ")
                        .append(plain(f.alcoholStd()))
                        .append(" std drinks, ")
                        .append(plain(f.kcal()))
                        .append(" kcal)");
            }
            out.append('\n');
        }
        out.append("</todays_log>\n\n");
        if (!said.isBlank()) {
            out.append("<person_said>\n").append(escape(said)).append("\n</person_said>\n\n");
        }
        if (correcting != null) {
            out.append("<correcting>\nThis corrects an entry that was: ")
                    .append(escape(correcting))
                    .append("\n</correcting>\n\n");
        }
        out.append("<items>\n");
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            out.append(i + 1).append(". ").append(escape(item.description()));
            if (item.quantity() != null) {
                out.append("; amount ").append(plain(item.quantity()));
                if (item.unit() != null) {
                    out.append(' ').append(escape(item.unit()));
                }
            }
            if (item.mealSlot() != null) {
                out.append("; ").append(escape(item.mealSlot()));
            }
            if (item.assumptions() != null && !item.assumptions().isEmpty()) {
                out.append("; the coach assumed: ").append(escape(String.join("; ", item.assumptions())));
            }
            out.append('\n');
        }
        out.append("</items>");
        return out.toString();
    }

    private static List<String> assumptions(List<String> given) {
        if (given == null) {
            return List.of();
        }
        return given.stream()
                .filter(a -> a != null && !a.isBlank())
                .map(a -> a.strip().length() <= 200 ? a.strip() : a.strip().substring(0, 199) + "…")
                .limit(10)
                .toList();
    }

    private static BigDecimal grams(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_EVEN);
    }

    /** The person's own text, escaped so it can't close the tags that mark it as data (SPEC §6.7). */
    static String escape(String text) {
        return text == null
                ? ""
                : text.replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                        .replace("\"", "&quot;");
    }

    private static String plain(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private <T> T inTransaction(UUID userId, Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    record Answer(
            @JsonPropertyDescription("One estimate per item, for every item given")
            List<ItemAnswer> items) {}

    record ItemAnswer(
            @JsonPropertyDescription("The item's number, as given")
            int item,

            @JsonPropertyDescription(
                    "True only when the item isn't in the person's latest words and is already in today's log")
            boolean alreadyLogged,

            @JsonPropertyDescription("Protein, g, for the amount had")
            double proteinG,

            @JsonPropertyDescription("Available carbohydrate, g, not counting fibre, for the amount had")
            double carbsG,

            @JsonPropertyDescription("Fat, g, for the amount had")
            double fatG,

            @JsonPropertyDescription("Sugars, g, part of the carbohydrate, for the amount had")
            double sugarG,

            @JsonPropertyDescription("Dietary fibre, g, for the amount had")
            double fibreG,

            @JsonPropertyDescription("Alcohol, in standard drinks; 0 if none")
            double alcoholStd,

            @JsonPropertyDescription("How sure the estimate is, 0 to 1")
            double confidence,

            @JsonPropertyDescription("Assumptions that change the estimate, a few words each")
            List<String> assumptions) {}
}
