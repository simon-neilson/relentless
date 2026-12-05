package app.relentless.stats.working;

import app.relentless.ai.AiCall;
import app.relentless.ai.AiGateway;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.PromptAssembler;
import app.relentless.ai.TaskSettings;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.ai.usage.UsageRecord;
import app.relentless.coach.CoachGuard;
import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.Explainer;
import app.relentless.stats.Metrics;
import app.relentless.stats.RestingBurnForCoach;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.calc.FigurePreviews;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.working.WorkingApi.SuggestionsStatus;
import app.relentless.stats.working.WorkingApi.WorkingSuggestion;
import app.relentless.stats.working.WorkingApi.WorkingSuggestions;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's suggested setting changes for a Show the working figure (FR-TRD-10), written by the
 * {@code working_suggest} task. They're written when the card is opened and kept until the figure's
 * working changes: its data, its settings or its day. Every suggestion is checked before it's shown:
 * a setting the figure uses, a value inside its range and different from now. The engine works out
 * what each does to the figure, so no figure comes from the model. A suggestion never applies itself.
 */
@Service
public class WorkingSuggestionsService {

    static final String TASK = "working_suggest";
    static final int MAX_SUGGESTIONS = 3;

    private static final Logger log = LoggerFactory.getLogger(WorkingSuggestionsService.class);

    private final Explainer explainer;
    private final CalculationCards cards;
    private final SettingsCatalog catalog;
    private final SnapshotLoader loader;
    private final Metrics metrics;
    private final CoachGuard guard;
    private final AiSettingsService aiSettings;
    private final ObjectProvider<BudgetGuard> budget;
    private final PromptAssembler prompts;
    private final AiGateway gateway;
    private final UsageLedger ledger;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JdbcTemplate jdbc;
    private final SealedValues sealed;
    private final JsonMapper json;
    private final Clock clock;

    WorkingSuggestionsService(
            Explainer explainer,
            CalculationCards cards,
            SettingsCatalog catalog,
            SnapshotLoader loader,
            Metrics metrics,
            CoachGuard guard,
            AiSettingsService aiSettings,
            ObjectProvider<BudgetGuard> budget,
            PromptAssembler prompts,
            AiGateway gateway,
            UsageLedger ledger,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JdbcTemplate jdbc,
            SealedValues sealed,
            JsonMapper json,
            Clock clock) {
        this.explainer = explainer;
        this.cards = cards;
        this.catalog = catalog;
        this.loader = loader;
        this.metrics = metrics;
        this.guard = guard;
        this.aiSettings = aiSettings;
        this.budget = budget;
        this.prompts = prompts;
        this.gateway = gateway;
        this.ledger = ledger;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.jdbc = jdbc;
        this.sealed = sealed;
        this.json = json;
        this.clock = clock;
    }

    /** What's stored for a figure: the suggestions as written, and the ones put off. */
    record Stored(String inputHash, Written written, List<Put> dismissed, Instant writtenAt) {}

    /** A suggestion put off with Not now. */
    record Put(String key, String value) {}

    static final String BODY = "working_suggestion.body";
    static final String DISMISSED = "working_suggestion.dismissed";

    /** The checked suggestions as they're stored. */
    record Written(List<WorkingSuggestion> suggestions, List<String> notes, String settingsLookRight) {}

    /**
     * The suggestions for a figure on a day, written now if the figure's working has changed since
     * they last were.
     */
    public WorkingSuggestions suggestions(UUID userId, String figure, LocalDate date) {
        cardFor(figure);
        if (!guard.aiAllowed(userId)) {
            return empty(figure, date, SuggestionsStatus.OFF);
        }
        Prepared prepared = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            TaskSettings task = aiSettings.settings(userId, TASK);
            Explanation explanation = explainer.explain(userId, figure, date, null, null, null);
            return new Prepared(task, explanation, hash(explanation), stored(userId, figure));
        });
        Explanation explanation = prepared.explanation();
        LocalDate day = explanation.date();
        if (!prepared.task().enabled()) {
            return empty(figure, day, SuggestionsStatus.OFF);
        }
        Stored stored = prepared.stored();
        if (stored != null && stored.inputHash().equals(prepared.hash())) {
            return view(figure, day, stored);
        }
        try {
            budget.ifAvailable(b -> b.check(userId));
        } catch (ErrorResponseException e) {
            return empty(figure, day, SuggestionsStatus.PAUSED);
        }
        CalculationCards.Card card = cardFor(figure, explanation);
        Optional<Reply> reply = write(userId, prepared.task(), card, explanation);
        if (reply.isEmpty()) {
            return empty(figure, day, SuggestionsStatus.FAILED);
        }
        Written written = check(userId, card, explanation, reply.get());
        Instant now = clock.instant();
        transactions.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(userId);
            jdbc.update(
                    """
                    insert into working_suggestion (user_id, figure, input_hash, body, dismissed, model, created_at)
                    values (?, ?, ?, ?, ?, ?, ?)
                    on conflict (user_id, figure) do update
                        set input_hash = excluded.input_hash, body = excluded.body, dismissed = excluded.dismissed,
                            model = excluded.model, created_at = excluded.created_at
                    """,
                    userId,
                    figure,
                    prepared.hash(),
                    sealed.seal(userId, BODY, json.writeValueAsString(written)),
                    sealed.seal(userId, DISMISSED, "[]"),
                    prepared.task().model(),
                    Timestamp.from(now));
        });
        return view(figure, day, new Stored(prepared.hash(), written, List.of(), now));
    }

    /** Not now: hides a suggestion until the figure's working changes. */
    public void dismiss(UUID userId, String figure, String key, Object value) {
        cardFor(figure);
        transactions.executeWithoutResult(status -> {
            rowLevelSecurity.bindUser(userId);
            // Sealed with the person's key (FR-KEY-01), so the list is added to here, not in SQL.
            List<byte[]> rows = jdbc.queryForList(
                    "select dismissed from working_suggestion where user_id = ? and figure = ? for update",
                    byte[].class,
                    userId,
                    figure);
            if (rows.isEmpty()) {
                return;
            }
            List<Put> dismissed = new ArrayList<>(
                    json.readValue(sealed.text(userId, DISMISSED, rows.getFirst()), new TypeReference<List<Put>>() {}));
            dismissed.add(new Put(key, String.valueOf(value)));
            jdbc.update(
                    "update working_suggestion set dismissed = ? where user_id = ? and figure = ?",
                    sealed.seal(userId, DISMISSED, json.writeValueAsString(dismissed)),
                    userId,
                    figure);
        });
    }

    private record Prepared(TaskSettings task, Explanation explanation, String hash, Stored stored) {}

    private CalculationCards.Card cardFor(String figure) {
        if (figure == null || figure.equals("aggregate")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Suggestions need a figure with its own working");
        }
        return cards.find(figure)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No working for " + figure));
    }

    /**
     * The card for the figure as this sheet worked it out: the method it used is among the settings
     * the sheet lists, so the suggestions stay within what that method reads.
     */
    CalculationCards.Card cardFor(String figure, Explanation explanation) {
        Map<String, Object> used = new HashMap<>();
        explanation.settings().forEach(setting -> used.put(setting.key(), setting.value()));
        return cards.find(figure, used).orElseThrow();
    }

    private WorkingSuggestions empty(String figure, LocalDate date, SuggestionsStatus status) {
        return new WorkingSuggestions(figure, date, status, List.of(), List.of(), null, null);
    }

    private static WorkingSuggestions view(String figure, LocalDate day, Stored stored) {
        List<WorkingSuggestion> shown = stored.written().suggestions().stream()
                .filter(s -> stored.dismissed().stream()
                        .noneMatch(p -> p.key().equals(s.key()) && p.value().equals(String.valueOf(s.value()))))
                .toList();
        return new WorkingSuggestions(
                figure,
                day,
                SuggestionsStatus.READY,
                shown,
                stored.written().notes(),
                stored.written().settingsLookRight(),
                stored.writtenAt());
    }

    private Stored stored(UUID userId, String figure) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select input_hash, body, dismissed, created_at
                  from working_suggestion where user_id = ? and figure = ?
                """, userId, figure);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        try {
            return new Stored(
                    (String) row.get("input_hash"),
                    json.readValue(sealed.text(userId, BODY, row.get("body")), Written.class),
                    json.readValue(
                            sealed.text(userId, DISMISSED, row.get("dismissed")), new TypeReference<List<Put>>() {}),
                    ((Timestamp) row.get("created_at")).toInstant());
        } catch (JacksonException e) {
            // Written in an older shape: write them again.
            return null;
        }
    }

    /** Changes whenever anything on the sheet does: its data, its settings or its day. */
    String hash(Explanation explanation) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((cards.version() + "|" + json.writeValueAsString(explanation))
                            .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Optional<Reply> write(UUID userId, TaskSettings task, CalculationCards.Card card, Explanation explanation) {
        Map<String, Object> current = currentValues(userId);
        List<TextBlockParam> system = transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return prompts.system(userId, task, explanation.date());
        });
        MessageCreateParams structured = MessageCreateParams.builder()
                .model(task.model())
                .maxTokens(task.maxOutputTokens())
                .addUserMessage(userMessage(card, explanation, current))
                .outputConfig(Reply.class)
                .build()
                .rawParams();
        MessageCreateParams params = structured.toBuilder()
                .systemOfTextBlockParams(system)
                .outputConfig(structured.outputConfig().orElseThrow().toBuilder()
                        .effort(OutputConfig.Effort.of(task.effort()))
                        .build())
                .build();
        Message message;
        long started = System.nanoTime();
        try {
            message =
                    gateway.create(new AiCall(userId, task.task()), params, Duration.ofSeconds(task.timeoutSeconds()));
        } catch (AnthropicException | IllegalStateException e) {
            log.warn("Working suggestions failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
        StopReason stopped = message.stopReason().orElse(StopReason.END_TURN);
        ledger.record(new UsageRecord(
                userId,
                TASK,
                PersonalAi.recordedModel(task.model(), message),
                null,
                message.usage().inputTokens(),
                message.usage().outputTokens(),
                message.usage().cacheReadInputTokens().orElse(0L),
                message.usage().cacheCreationInputTokens().orElse(0L),
                (System.nanoTime() - started) / 1_000_000,
                false,
                0,
                stopped.equals(StopReason.END_TURN) ? null : stopped.asString()));
        if (!stopped.equals(StopReason.END_TURN)) {
            log.warn("Working suggestions stopped early: {}", stopped.asString());
            return Optional.empty();
        }
        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(block -> block.text())
                .collect(Collectors.joining());
        try {
            return Optional.ofNullable(json.readValue(text, Reply.class));
        } catch (JacksonException e) {
            log.warn("Working suggestions weren't the JSON asked for");
            return Optional.empty();
        }
    }

    private Map<String, Object> currentValues(UUID userId) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return loader.load(userId).params().asSettings();
        });
    }

    /** The figure's card, its settings with their ranges, and its working, all marked as data. */
    String userMessage(CalculationCards.Card card, Explanation explanation, Map<String, Object> current) {
        StringBuilder text = new StringBuilder();
        text.append("Suggest setting changes for this figure, if any would help.\n\n<calculation_card figure=\"")
                .append(card.figure())
                .append("\">\n")
                .append(card.name())
                .append(": ")
                .append(card.what())
                .append("\nUses:\n");
        card.uses().forEach(line -> text.append("- ").append(line).append('\n'));
        text.append("Ignores:\n");
        card.ignores().forEach(line -> text.append("- ").append(line).append('\n'));
        text.append("Can't tell:\n");
        card.cantTell().forEach(line -> text.append("- ").append(line).append('\n'));
        text.append("</calculation_card>\n\n<settings>\n");
        for (String key : card.settings()) {
            SettingDefinition definition = catalog.find(key).orElseThrow();
            text.append("- ")
                    .append(key)
                    .append(" (")
                    .append(cards.settingName(key))
                    .append("): now ")
                    .append(current.get(key))
                    .append(", default ")
                    .append(definition.defaultValue())
                    .append(", ")
                    .append(range(definition))
                    .append(". ")
                    .append(definition.description())
                    .append('\n');
        }
        // Resting burn is read as its sheet reads; the rest as their working.
        Object working = explanation.bmr() == null ? explanation : RestingBurnForCoach.sheet(explanation);
        text.append("</settings>\n\n<working>\n")
                .append(json.writeValueAsString(working).replace("<", "&lt;").replace(">", "&gt;"))
                .append("\n</working>");
        return text.toString();
    }

    static String range(SettingDefinition definition) {
        return switch (definition.type()) {
            case BOOLEAN -> "true or false";
            case CHOICE -> "one of " + String.join(", ", definition.choices());
            default ->
                "from " + definition.min().stripTrailingZeros().toPlainString() + " to "
                        + definition.max().stripTrailingZeros().toPlainString()
                        + (definition.nullable() ? ", or null to unset" : "");
        };
    }

    /**
     * Keeps the suggestions that change a setting the figure uses to an allowed value other than its
     * own, at most three, and works out what each does to the figure with the engine.
     */
    Written check(UUID userId, CalculationCards.Card card, Explanation explanation, Reply reply) {
        Map<String, Object> current = currentValues(userId);
        List<WorkingSuggestion> kept = new ArrayList<>();
        for (Suggested s : reply.suggestions() == null ? List.<Suggested>of() : reply.suggestions()) {
            if (kept.size() == MAX_SUGGESTIONS || s == null || s.setting() == null || s.reason() == null) {
                continue;
            }
            if (!card.settings().contains(s.setting())) {
                continue;
            }
            SettingDefinition definition = catalog.find(s.setting()).orElseThrow();
            JsonNode value = parse(s.value());
            if (value == null || definition.problemWith(value).isPresent()) {
                continue;
            }
            Object plain = plain(value);
            if (same(plain, current.get(s.setting()))
                    || kept.stream().anyMatch(k -> k.key().equals(s.setting()))) {
                continue;
            }
            Double with = figureWith(userId, explanation, s.setting(), plain);
            kept.add(new WorkingSuggestion(
                    s.setting(),
                    cards.settingName(s.setting()),
                    plain,
                    current.get(s.setting()),
                    s.reason().strip(),
                    explanation.value(),
                    with));
        }
        List<String> notes = reply.notes() == null
                ? List.of()
                : reply.notes().stream()
                        .filter(Objects::nonNull)
                        .map(String::strip)
                        .filter(n -> !n.isEmpty())
                        .limit(3)
                        .toList();
        String lookRight = kept.isEmpty()
                        && reply.settingsLookRight() != null
                        && !reply.settingsLookRight().isBlank()
                ? reply.settingsLookRight().strip()
                : null;
        return new Written(kept, notes, lookRight);
    }

    private Double figureWith(UUID userId, Explanation explanation, String key, Object value) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            java.util.HashMap<String, Object> change = new java.util.HashMap<>();
            change.put(key, value);
            Snapshot run;
            try {
                run = loader.load(userId, change);
            } catch (IllegalArgumentException e) {
                return null;
            }
            LocalDate day = explanation.date();
            return metrics.series(FigurePreviews.metric(explanation.figure()), run, day, day).values().stream()
                    .findFirst()
                    .map(DailyValue::value)
                    .map(v -> (double) Math.round(v))
                    .orElse(null);
        });
    }

    private JsonNode parse(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        try {
            return json.readTree(text);
        } catch (JacksonException e) {
            // A choice written without quotes.
            return json.getNodeFactory().stringNode(text);
        }
    }

    static Object plain(JsonNode node) {
        if (node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber()) {
            return node.intValue();
        }
        if (node.isNumber()) {
            return node.doubleValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.stringValue();
    }

    static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) {
            return Math.abs(x.doubleValue() - y.doubleValue()) < 1e-9;
        }
        return Objects.equals(a, b);
    }

    /** What the task writes. */
    record Reply(
            @JsonPropertyDescription("Up to three setting changes, most useful first; none is fine")
            List<Suggested> suggestions,

            @JsonPropertyDescription("Causes in the data rather than a setting, in a sentence each")
            List<String> notes,

            @JsonPropertyDescription(
                    "When nothing is suggested, a sentence saying the settings look right for the data")
            String settingsLookRight) {}

    record Suggested(
            @JsonPropertyDescription("The setting's key, exactly as in <settings>")
            String setting,

            @JsonPropertyDescription("The new value as JSON: a number, true or false, or a choice in quotes")
            String value,

            @JsonPropertyDescription("Why, in one or two short plain sentences using figures from <working>")
            String reason) {}
}
