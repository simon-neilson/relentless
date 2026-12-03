package app.relentless.stats.working;

import app.relentless.coach.output.ReportMarkup;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.SnapshotLoader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offers a setting change as a Preview button in an answer about a figure (FR-TRD-11). The change is
 * checked here, against the figure's calculation card and the setting's range, and never applied:
 * the button opens the settings preview (FR-ENG-02), and the person decides.
 */
@Component
class OfferSettingPreviewTool implements CoachTool {

    static final int MAX_PER_ANSWER = 2;

    private final CalculationCards cards;
    private final SettingsCatalog catalog;
    private final SnapshotLoader loader;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    OfferSettingPreviewTool(
            CalculationCards cards,
            SettingsCatalog catalog,
            SnapshotLoader loader,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json) {
        this.cards = cards;
        this.catalog = catalog;
        this.loader = loader;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public String name() {
        return "offer_setting_preview";
    }

    @Override
    public String description() {
        return "Offer one setting change for a Show the working figure as a Preview button. The setting must be one"
                + " the figure uses and the value inside its allowed range. Returns a marker to put on a line of its"
                + " own; the person previews the change and decides. Nothing is applied.";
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
                        "setting",
                        Map.of("type", "string", "description", "The setting's key, from get_working"),
                        "value",
                        Map.of(
                                "description",
                                "The new value: a number, true or false, or one of the setting's choices",
                                "type",
                                List.of("number", "boolean", "string"))),
                "required",
                List.of("figure", "setting", "value"));
    }

    @Override
    public ToolResult call(ToolCall call) {
        JsonNode input = call.input();
        String figure = text(input, "figure");
        String key = text(input, "setting");
        JsonNode value = input == null ? null : input.get("value");
        if (figure == null || figure.equals("aggregate") || cards.find(figure).isEmpty()) {
            return error("There's no working sheet for that figure.");
        }
        Map<String, Object> settings = transactions.execute(status -> {
            rowLevelSecurity.bindUser(call.userId());
            return loader.load(call.userId()).params().asSettings();
        });
        // The card for the method in use: a setting another method reads would change nothing.
        Optional<CalculationCards.Card> card = cards.find(figure, settings);
        if (key == null || !card.get().settings().contains(key)) {
            return error("That figure doesn't use that setting. It uses "
                    + String.join(", ", card.get().settings()) + ".");
        }
        SettingDefinition definition = catalog.find(key).orElseThrow();
        if (value == null || value.isNull()) {
            return error("Give a value.");
        }
        Optional<String> problem = definition.problemWith(value);
        if (problem.isPresent()) {
            return error(problem.get() + " Allowed: " + WorkingSuggestionsService.range(definition) + ".");
        }
        Object plain = WorkingSuggestionsService.plain(value);
        Object current = settings.get(key);
        if (WorkingSuggestionsService.same(plain, current)) {
            return error("That's the setting's value now.");
        }
        if (call.notes().previews().size() >= MAX_PER_ANSWER) {
            return error("Offer at most " + MAX_PER_ANSWER + " changes in one answer.");
        }
        String marker =
                ReportMarkup.previewMarker(key, String.valueOf(plain), cards.settingName(key), String.valueOf(current));
        call.notes().addPreview(marker);
        return ToolResult.ok(json.createObjectNode()
                .put("marker", marker)
                .put("setting", cards.settingName(key))
                .put("note", "Put the marker on a line of its own. The person previews the change and decides."));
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
