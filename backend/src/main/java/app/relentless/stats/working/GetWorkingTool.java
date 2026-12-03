package app.relentless.stats.working;

import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.Explainer;
import app.relentless.stats.RestingBurnForCoach;
import app.relentless.stats.SnapshotLoader;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Everything on one Show the working sheet, for the coach answering a question about it (FR-TRD-11):
 * the figure, its working, the settings it uses with their ranges, and its calculation card. Citable,
 * so every figure in the answer points back to the working (FR-COACH-06).
 */
@Component
class GetWorkingTool implements CoachTool {

    private final Explainer explainer;
    private final CalculationCards cards;
    private final SettingsCatalog catalog;
    private final SnapshotLoader loader;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    GetWorkingTool(
            Explainer explainer,
            CalculationCards cards,
            SettingsCatalog catalog,
            SnapshotLoader loader,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.explainer = explainer;
        this.cards = cards;
        this.catalog = catalog;
        this.loader = loader;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public String name() {
        return "get_working";
    }

    @Override
    public String description() {
        return "Everything on the Show the working sheet for one figure on one day: the figure, its equation filled in,"
                + " the days behind it, its notes, the settings it uses (each with its plain name, value now, default"
                + " and allowed range) and its calculation card (what it uses, ignores and can't tell). Call it first"
                + " when asked about a figure.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type",
                "object",
                "properties",
                Map.of(
                        "figure",
                        Map.of("type", "string", "description", "The figure, such as bmr.estimate"),
                        "date",
                        Map.of("type", "string", "format", "date", "description", "The day; today when left out")),
                "required",
                List.of("figure"));
    }

    @Override
    public boolean citable() {
        return true;
    }

    @Override
    public ToolResult call(ToolCall call) {
        String figure = text(call.input(), "figure");
        if (figure == null || figure.equals("aggregate") || cards.find(figure).isEmpty()) {
            return error("There's no working sheet for that figure.");
        }
        LocalDate date;
        try {
            String day = text(call.input(), "date");
            date = day == null ? null : LocalDate.parse(day);
        } catch (DateTimeParseException e) {
            return error("date must be a day, as YYYY-MM-DD.");
        }
        Explanation explanation = explainer.explain(call.userId(), figure, date, null, null, null);
        Map<String, Object> current = transactions.execute(status -> {
            rowLevelSecurity.bindUser(call.userId());
            return loader.load(call.userId()).params().asSettings();
        });
        // The card for the method in use: what it uses, and the settings that move it.
        Optional<CalculationCards.Card> card = cards.find(figure, current);

        // Resting burn is read as its sheet reads, whole kcal and all; the rest as their working.
        boolean restingBurn = explanation.bmr() != null;
        ObjectNode out = json.createObjectNode();
        out.put("figure", explanation.figure());
        out.put("label", explanation.label());
        if (explanation.value() == null) {
            out.putNull("value");
        } else if (restingBurn) {
            out.put("value", Math.round(explanation.value()));
        } else {
            out.put("value", explanation.value());
        }
        out.put("unit", explanation.unit());
        out.put("from", explanation.date().toString());
        out.put("to", explanation.date().toString());
        out.set("working", json.valueToTree(restingBurn ? RestingBurnForCoach.sheet(explanation) : explanation));
        ArrayNode settings = out.putArray("settings");
        for (String key : card.get().settings()) {
            SettingDefinition definition = catalog.find(key).orElseThrow();
            ObjectNode setting = settings.addObject();
            setting.put("key", key);
            setting.put("name", cards.settingName(key));
            setting.set("now", json.valueToTree(current.get(key)));
            setting.set("default", json.valueToTree(definition.defaultValue()));
            setting.put("allowed", WorkingSuggestionsService.range(definition));
            setting.put("what", definition.description());
        }
        ObjectNode about = out.putObject("calculationCard");
        about.put("name", card.get().name());
        about.put("what", card.get().what());
        about.set("uses", json.valueToTree(card.get().uses()));
        about.set("ignores", json.valueToTree(card.get().ignores()));
        about.set("cantTell", json.valueToTree(card.get().cantTell()));
        return ToolResult.ok(out);
    }

    private static String text(JsonNode input, String field) {
        JsonNode node = input == null ? null : input.get(field);
        return node != null && node.isString() && !node.stringValue().isBlank()
                ? node.stringValue().strip()
                : null;
    }

    private ToolResult error(String message) {
        return ToolResult.error(json.createObjectNode().put("error", message));
    }
}
