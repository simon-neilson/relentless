package app.relentless.money;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.common.db.RowLevelSecurity;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's category suggestions (FR-MON-05 step 3): for records no rule or starter word placed, one
 * batch asks Claude for a category from the person's own, given only each record's cleaned
 * description, amount and date, with no account names or numbers. A suggestion is saved unconfirmed,
 * shown muted until the person confirms it. Nothing is asked while Coach can see your money is off,
 * and no record from a bank feed is sent (FR-MON-15, FR-MON-17).
 *
 * <p>It runs under the {@code import_map} task's settings (categorising belongs to getting records in),
 * after the budget check, with the call in the usage ledger. Any failure suggests nothing, and the
 * records stay on To review.
 */
@Service
public class MoneySuggestions {

    static final String TASK = "import_map";

    /** The most records one batch sends. */
    static final int MAX_RECORDS = 100;

    /** How far back records are looked at. */
    static final int DAYS = 92;

    private static final Logger log = LoggerFactory.getLogger(MoneySuggestions.class);

    private static final String SYSTEM = """
            You sort someone's bank records into their own spending categories.
            Each record has a number, a date, an amount (negative is money out) and the bank's description,
            cleaned. For each, choose the one category from the list it most likely belongs to, by its exact
            name, or null when you can't tell. Money out goes in a SPENDING category; money in goes in an
            INCOME category; a move between their own accounts goes in a TRANSFER or SAVINGS one. Don't
            guess from too little: a bare reference number or a person's name is null.""";

    private final MoneyService money;
    private final MoneyTransactionRepository transactions;
    private final AiGateway gateway;
    private final AiSettingsService settings;
    private final ObjectProvider<BudgetGuard> budget;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate tx;
    private final JsonMapper json;

    MoneySuggestions(
            MoneyService money,
            MoneyTransactionRepository transactions,
            AiGateway gateway,
            AiSettingsService settings,
            ObjectProvider<BudgetGuard> budget,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate tx,
            JsonMapper json) {
        this.money = money;
        this.transactions = transactions;
        this.gateway = gateway;
        this.settings = settings;
        this.budget = budget;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.tx = tx;
        this.json = json;
    }

    /** Suggests categories for the records that need one, and returns how many it placed. */
    public int suggest(UUID userId) {
        Batch batch = tx.execute(status -> batch(userId));
        if (batch == null || batch.records().isEmpty() || batch.categories().isEmpty()) {
            return 0;
        }
        TaskSettings task = batch.task();
        try {
            budget.ifAvailable(guard -> guard.check(userId));
        } catch (ErrorResponseException e) {
            log.info("Money suggestions skipped: AI is paused");
            return 0;
        }
        List<Suggestion> suggestions = ask(userId, task, batch);
        if (suggestions.isEmpty()) {
            return 0;
        }
        Integer placed = tx.execute(status -> apply(userId, batch, suggestions));
        return placed == null ? 0 : placed;
    }

    // --- Reading what to send ---

    private record Row(int n, UUID id, LocalDate on, long cents, String description) {}

    private record Cat(UUID id, String name, MoneyStarters.CategoryKind kind) {}

    private record Batch(TaskSettings task, List<Row> records, List<Cat> categories) {}

    private @Nullable Batch batch(UUID userId) {
        MoneySettings s;
        try {
            s = money.on(userId);
        } catch (ErrorResponseException e) {
            return null;
        }
        if (!s.isCoachCanSee()) {
            return null;
        }
        rowLevelSecurity.bindUser(userId);
        TaskSettings task = settings.settings(userId, TASK);
        if (task == null || !task.enabled()) {
            return null;
        }
        LocalDate today = money.today(userId);
        MoneyService.Data data = money.data(userId, today);
        List<Cat> cats = new ArrayList<>();
        for (MoneyCategory c : data.categories()) {
            if (c.getArchivedAt() == null) {
                cats.add(new Cat(c.getId(), c.getName(), c.getKind()));
            }
        }
        List<MoneyTransaction> waiting = data.records().stream()
                .filter(t -> t.getCategoryId() == null)
                .filter(t -> t.getTransferPairId() == null && !t.isPending())
                .filter(t -> t.getSource() != MoneyTransaction.Source.FEED)
                .filter(t -> !blank(t.getDescriptionClean()))
                .filter(t -> !t.getOccurredOn().isBefore(today.minusDays(DAYS)))
                .sorted(Comparator.comparing(MoneyTransaction::getOccurredOn).reversed())
                .limit(MAX_RECORDS)
                .toList();
        List<Row> rows = new ArrayList<>();
        int n = 1;
        for (MoneyTransaction t : waiting) {
            String description = t.getDescriptionClean();
            rows.add(new Row(
                    n++, t.getId(), t.getOccurredOn(), t.getAmountCents(), description == null ? "" : description));
        }
        return new Batch(task, rows, cats);
    }

    // --- Asking ---

    private List<Suggestion> ask(UUID userId, TaskSettings task, Batch batch) {
        String categories = batch.categories().stream()
                .map(c -> "- " + c.name() + " (" + c.kind().name() + ")")
                .collect(Collectors.joining("\n"));
        String records = batch.records().stream()
                .map(r -> r.n() + ". " + r.on() + " | " + BigDecimal.valueOf(r.cents(), 2) + " | " + r.description())
                .collect(Collectors.joining("\n"));
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .system(SYSTEM)
                .addUserMessage("Categories:\n" + categories + "\n\nRecords:\n" + records)
                .outputConfig(Suggestions.class)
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
            log.warn("Money suggestions failed: {}", e.getClass().getSimpleName());
            return List.of();
        }
        StopReason stopped = reply.stopReason().orElse(StopReason.END_TURN);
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
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Money suggestions stopped early: {}", stopped.asString());
            return List.of();
        }
        String text = reply.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        try {
            Suggestions parsed = json.readValue(text, Suggestions.class);
            return parsed == null || parsed.suggestions() == null ? List.of() : parsed.suggestions();
        } catch (JacksonException e) {
            log.warn("Money suggestions weren't the JSON asked for");
            return List.of();
        }
    }

    // --- Saving ---

    private int apply(UUID userId, Batch batch, List<Suggestion> suggestions) {
        rowLevelSecurity.bindUser(userId);
        Map<Integer, Row> byNumber = new HashMap<>();
        for (Row r : batch.records()) {
            byNumber.put(r.n(), r);
        }
        Map<String, Cat> byName = new HashMap<>();
        for (Cat c : batch.categories()) {
            byName.putIfAbsent(c.name().strip().toLowerCase(Locale.ROOT), c);
        }
        int placed = 0;
        for (Suggestion s : suggestions) {
            Row row = byNumber.get(s.n());
            String name = s.category();
            if (row == null || name == null) {
                continue;
            }
            Cat cat = byName.get(name.strip().toLowerCase(Locale.ROOT));
            if (cat == null || !fits(cat.kind(), row.cents())) {
                continue;
            }
            MoneyTransaction t =
                    transactions.findByIdAndUserId(row.id(), userId).orElse(null);
            // Placed or changed since it was sent: the person's choice stands.
            if (t == null || t.getDeletedAt() != null || t.getCategoryId() != null) {
                continue;
            }
            t.categorise(cat.id(), false);
            transactions.save(t);
            placed++;
        }
        log.info(
                "Money suggestions: {} of {} records placed",
                placed,
                batch.records().size());
        return placed;
    }

    private static boolean blank(@Nullable String text) {
        return text == null || text.isBlank();
    }

    /** Money out goes in spending, money in in income; transfers and savings take either. */
    private static boolean fits(MoneyStarters.CategoryKind kind, long cents) {
        return switch (kind) {
            case SPENDING -> cents < 0;
            case INCOME -> cents > 0;
            case TRANSFER, SAVINGS -> true;
        };
    }

    record Suggestions(List<Suggestion> suggestions) {}

    record Suggestion(
            @JsonPropertyDescription("The record's number") int n,

            @JsonPropertyDescription("The category's exact name from the list, or null") @Nullable
            String category) {}
}
