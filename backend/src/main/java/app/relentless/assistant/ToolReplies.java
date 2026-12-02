package app.relentless.assistant;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.HistoryApi;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.DayService;
import app.relentless.logging.EntriesApi;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the assistant's write tools hand back (§6.8): the change's metadata, the entries trimmed to
 * what Claude needs with the day's totals, and the APPLIED event the app shows with Undo.
 */
@Component
class ToolReplies {

    private final DayService days;
    private final JsonMapper json;

    ToolReplies(DayService days, JsonMapper json) {
        this.days = days;
        this.json = json;
    }

    ChangeMeta meta(ToolCall call) {
        ChangeOrigin origin = switch (call.task()) {
            case "photo" -> ChangeOrigin.PHOTO;
            case "backfill" -> ChangeOrigin.BACKFILL;
            default -> ChangeOrigin.CHAT;
        };
        return new ChangeMeta(origin, null, call.idempotencyKey(), call.conversationId(), null, null);
    }

    /** What Claude sees after a write, and the APPLIED event the app shows with Undo. */
    ToolResult logged(ToolCall call, EntriesApi.ChangeResult result, String kind) {
        String verb = switch (kind) {
            case "entries_changed" -> "Changed ";
            case "entries_deleted" -> "Removed ";
            default -> "Logged ";
        };
        return logged(call, result, kind, verb + EntryWords.summary(call, result.entries()));
    }

    ToolResult logged(ToolCall call, EntriesApi.ChangeResult result, String kind, String summary) {
        ObjectNode out = json.createObjectNode();
        out.put(
                "changesetId",
                result.changesetId() == null ? null : result.changesetId().toString());
        out.set("entries", brief(result.entries()));
        List<LocalDate> dates = result.entries().stream()
                .map(EntriesApi.Entry::occurredOn)
                .distinct()
                .toList();
        if (dates.size() == 1) {
            out.set(
                    "dayTotals",
                    json.valueToTree(days.get(call.userId(), dates.getFirst()).totals()));
        }
        return ToolResult.ok(
                out,
                AgentEvent.applied(new AgentEvent.Applied(
                        kind, summary, result.changesetId(), json.valueToTree(result.entries()))));
    }

    ToolResult applied(HistoryApi.ApplyResult result, String kind, String summary) {
        ObjectNode out = json.createObjectNode();
        out.put("changes", result.changes().size());
        out.put("conflicts", result.conflicts().size());
        if (result.changeset() == null) {
            out.put("message", "Nothing needed changing.");
            return ToolResult.ok(out);
        }
        out.put("changesetId", result.changeset().id().toString());
        return ToolResult.ok(
                out,
                AgentEvent.applied(new AgentEvent.Applied(
                        kind, summary, result.changeset().id(), json.valueToTree(result.changes()))));
    }

    /** Entries trimmed to what Claude needs (§6.8). */
    ArrayNode brief(List<EntriesApi.Entry> list) {
        ArrayNode out = json.createArrayNode();
        for (EntriesApi.Entry e : list) {
            ObjectNode n = out.addObject();
            n.put("id", e.id().toString());
            n.put("kind", e.kind().name().toLowerCase(Locale.ROOT));
            n.put("date", e.occurredOn().toString());
            if (e.time() != null) {
                n.put("time", e.time().toString());
            }
            n.put("description", e.description());
            switch (e.kind()) {
                case FOOD -> {
                    n.put("mealSlot", e.food().mealSlot().name().toLowerCase(Locale.ROOT));
                    n.put("kcal", e.food().kcal());
                    putIfPresent(n, "proteinG", e.food().proteinG());
                    putIfPresent(n, "quantity", e.food().quantity());
                    if (e.food().unit() != null) {
                        n.put("unit", e.food().unit());
                    }
                    putIfPresent(n, "alcoholStd", e.food().alcoholStd());
                }
                case ACTIVITY -> {
                    n.put("type", e.activity().type());
                    putIfPresent(n, "durationMin", e.activity().durationMin());
                    if (e.activity().steps() != null) {
                        n.put("steps", e.activity().steps());
                    }
                    putIfPresent(n, "activeKcal", e.activity().activeKcal());
                    n.put("source", e.source().name().toLowerCase(Locale.ROOT));
                }
                case MEASUREMENT -> {
                    n.put("type", e.measurement().typeKey());
                    putIfPresent(n, "value", e.measurement().value());
                    putIfPresent(n, "value2", e.measurement().value2());
                    n.put("unit", e.measurement().unit());
                }
            }
            if (e.provenance() != null) {
                n.put("provenance", e.provenance().name().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    static void putIfPresent(ObjectNode node, String field, BigDecimal value) {
        if (value != null) {
            node.put(field, value);
        }
    }
}
