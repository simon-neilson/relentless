package app.relentless.sessions;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.bool;
import static app.relentless.ai.ToolSchemas.integer;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableOneOf;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.number;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangeOrigin;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.sessions.SessionCategoriesApi.ProposedSession;
import app.relentless.sessions.SessionCategoriesApi.ProposedTotal;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryInput;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeInput;
import app.relentless.sessions.SessionCategoriesApi.SessionTypeTotalInput;
import app.relentless.sessions.SessionProposals.Source;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the coach's and the Log assistant's session tools do (FR-TRN-39): read the person's types,
 * propose a category or a type, and log a session the person says they did. The tools themselves
 * are thin adapters, one for each AI surface. Each call binds the user; a problem comes back as an
 * {@link ErrorResponseException} whose detail Claude can act on.
 */
@Component
public class SessionTools {

    /**
     * The icons a category or type may name. The app draws each one; any other shows as a dot. Kept
     * in step with {@code mobile/lib/ui/session_icons.dart}.
     */
    public static final List<String> ICONS = List.of(
            "activity",
            "bed",
            "bike",
            "book-open",
            "brain",
            "code",
            "dumbbell",
            "eye",
            "flame",
            "footprints",
            "glasses",
            "graduation-cap",
            "guitar",
            "hand",
            "heart-pulse",
            "languages",
            "leaf",
            "moon",
            "mountain",
            "music",
            "palette",
            "pencil",
            "person-standing",
            "piano",
            "pill",
            "smile",
            "sparkles",
            "star",
            "stethoscope",
            "sun",
            "target",
            "timer",
            "trophy",
            "users",
            "waves");

    private static final List<String> RECORDS =
            List.of("weight", "reps", "time", "distance", "count", "number", "done");

    private final RowLevelSecurity rowLevelSecurity;
    private final SessionRegistryService registries;
    private final SessionProposals proposals;
    private final EntryService entries;
    private final JsonMapper json;

    SessionTools(
            RowLevelSecurity rowLevelSecurity,
            SessionRegistryService registries,
            SessionProposals proposals,
            EntryService entries,
            JsonMapper json) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.registries = registries;
        this.proposals = proposals;
        this.entries = entries;
        this.json = json;
    }

    // --- Schemas ---

    public static final String TYPES_DESCRIPTION = "The person's own session categories and types: each type's key,"
            + " name, category, other words, what its sets record, and whether it burns energy and counts as"
            + " exercise. Read it before logging a session or proposing a type, since everyone's are different.";

    public static Map<String, Object> typesSchema() {
        return object(properties(), List.of());
    }

    public static Map<String, Object> categorySchema() {
        return object(
                properties(
                        prop("name", string("Its name, in the person's words, such as they'd say it")),
                        prop("icon", nullableOneOf("An icon for it, or null", ICONS)),
                        prop("description", nullableString("A line on what belongs in it")),
                        prop("burnsEnergy", bool("Whether its sessions add to the day's burn: physical effort only")),
                        prop("exercise", bool("Whether its sessions count as exercise: active minutes, a workout")),
                        prop(
                                "coachBrief",
                                nullableString("How the coach treats its sessions, in a sentence or two, from"
                                        + " what the person said"))),
                List.of("name", "icon", "description", "burnsEnergy", "exercise", "coachBrief"));
    }

    public static Map<String, Object> typeSchema() {
        Map<String, Object> total = object(
                properties(
                        prop("name", string("Its name, such as Distance")),
                        prop("unit", string("Its unit, such as km or min")),
                        prop(
                                "from",
                                oneOf(
                                        "What it's worked out from: its sessions' MINUTES or DISTANCE, or RECORDED for"
                                                + " a figure a source brings, such as a progress count on a page",
                                        List.of("MINUTES", "DISTANCE", "RECORDED"))),
                        prop(
                                "per",
                                nullableOneOf("For a RATE only, what it's divided by", List.of("MINUTES", "DISTANCE"))),
                        prop(
                                "report",
                                oneOf("How it's reported over a week", List.of("SUM", "LATEST", "BEST", "RATE"))),
                        prop("better", nullableOneOf("For BEST, which way is best", List.of("MORE", "LESS")))),
                List.of("name", "unit", "from", "per", "report", "better"));
        return object(
                properties(
                        prop("name", string("Its name, in the person's words")),
                        prop("icon", nullableOneOf("An icon for it, or null for its category's", ICONS)),
                        prop(
                                "aliases",
                                array(
                                        "Other words the person uses for it, lower case; none another type has",
                                        string("A word"))),
                        prop(
                                "setRecords",
                                array("What each set of an exercise of it records", oneOf("A quantity", RECORDS))),
                        prop("totals", array("Named totals for a session, if any", total)),
                        prop("headlineTotal", nullableString("The name of the total it's compared on, or null")),
                        prop(
                                "better",
                                oneOf(
                                        "Whether more or less of it is better, or neither",
                                        List.of("MORE", "LESS", "NEITHER")))),
                List.of("name", "icon", "aliases", "setRecords", "totals", "headlineTotal", "better"));
    }

    /** One session: its day, time if known, minutes and distance. */
    public static Map<String, Object> sessionObjectSchema() {
        return object(
                properties(
                        prop("date", string("YYYY-MM-DD, the day it happened")),
                        prop("time", nullableString("Local time HH:MM, if shown")),
                        prop("minutes", integer("How long it took")),
                        prop("distanceKm", nullableNumber("The distance, if shown"))),
                List.of("date", "time", "minutes", "distanceKm"));
    }

    public static Map<String, Object> sessionSchema(String description) {
        return Map.of(
                "anyOf",
                List.of(
                        object(
                                properties(
                                        prop("date", string("YYYY-MM-DD, the day they did it")),
                                        prop("time", nullableString("Local time HH:MM, if they said")),
                                        prop("minutes", integer("How long it took, as they said")),
                                        prop("distanceKm", nullableNumber("The distance, if they said"))),
                                List.of("date", "time", "minutes", "distanceKm")),
                        Map.of("type", "null")),
                "description",
                description);
    }

    // --- Calls ---

    /** The person's live categories and types, for Claude. */
    @Transactional
    public JsonNode types(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        registries.seed(userId);
        SessionRegistry registry = registries.registry(userId);
        ObjectNode out = json.createObjectNode();
        ArrayNode categories = out.putArray("categories");
        for (SessionRegistry.Category c : registry.categories()) {
            if (c.archived()) {
                continue;
            }
            ObjectNode category = categories
                    .addObject()
                    .put("key", c.key())
                    .put("name", c.name())
                    .put("description", c.description())
                    .put("burnsEnergy", c.burnsEnergy())
                    .put("exercise", c.exercise());
            ArrayNode types = category.putArray("types");
            for (SessionRegistry.Type t : registry.typesIn(c)) {
                if (t.archived()) {
                    continue;
                }
                ObjectNode type = types.addObject()
                        .put("key", t.key())
                        .put("name", t.name())
                        .put("burnsEnergy", t.burns())
                        .put("exercise", t.countsAsExercise());
                t.aliases().forEach(type.putArray("otherWords")::add);
                t.setRecords().forEach(type.putArray("setRecords")::add);
                ArrayNode totals = type.putArray("totals");
                for (SessionCatalog.Total total : t.totals()) {
                    totals.addObject()
                            .put("key", total.key())
                            .put("name", total.name())
                            .put("unit", total.unit())
                            .put("from", total.from().name())
                            .put("report", total.report().name());
                }
            }
        }
        return out;
    }

    /** Proposes a category; nothing is saved until the person accepts. */
    @Transactional
    public JsonNode proposeCategory(UUID userId, JsonNode input, Source source) {
        rowLevelSecurity.bindUser(userId);
        SessionCategoryInput category = category(input.get("category"));
        UUID id = proposals.proposeCategory(userId, category, text(input, "reason"), source);
        return proposed(id);
    }

    /** Proposes a type, in one of their categories or a new one, with the session they did if any. */
    @Transactional
    public JsonNode proposeType(UUID userId, JsonNode input, Source source) {
        rowLevelSecurity.bindUser(userId);
        JsonNode newCategory = input.get("newCategory");
        UUID id = proposals.proposeType(
                userId,
                text(input, "categoryKey"),
                newCategory == null || newCategory.isNull() ? null : category(newCategory),
                type(input.get("type")),
                session(input.get("session")),
                text(input, "reason"),
                source);
        return proposed(id);
    }

    /** Proposes the sessions a page the person shared shows (FR-SRC-06); nothing is saved until they accept. */
    @Transactional
    public JsonNode proposePage(UUID userId, JsonNode input, Source source, LocalDate today) {
        rowLevelSecurity.bindUser(userId);
        List<ProposedSession> sessions = new ArrayList<>();
        JsonNode list = input.get("sessions");
        if (list != null && list.isArray()) {
            list.forEach(node -> sessions.add(session(node)));
        }
        List<ProposedTotal> totals = new ArrayList<>();
        JsonNode figures = input.get("totals");
        if (figures != null && figures.isArray()) {
            figures.forEach(node -> totals.add(total(node)));
        }
        UUID id = proposals.proposePage(
                userId, text(input, "typeKey"), sessions, totals, text(input, "reason"), source, today);
        return proposed(id);
    }

    /**
     * Logs a session of one of the person's types that they say they did (FR-TRN-45: only what was
     * done). {@code activeKcal} counts only where the type burns energy.
     */
    @Transactional
    public JsonNode logSession(UUID userId, JsonNode input, LocalDate today) {
        rowLevelSecurity.bindUser(userId);
        registries.seed(userId);
        String key = text(input, "typeKey");
        SessionRegistry.Type type = registries
                .registry(userId)
                .type(key == null ? "" : key)
                .filter(t -> !t.archived() && !t.category().archived())
                .orElseThrow(() ->
                        invalid("They have no session type with that key. Read their types, or" + " propose one."));
        ProposedSession session = session(input.get("session"));
        if (session == null) {
            throw invalid("Give the session's date and minutes.");
        }
        if (session.date().isAfter(today)) {
            throw invalid("A session is logged once it's done, never ahead.");
        }
        BigDecimal kcal = type.burns() ? decimal(input, "activeKcal") : null;
        String description = text(input, "description");
        var result = entries.logBound(
                userId,
                List.of(new EntriesApi.EntryInput(
                        EntryKind.ACTIVITY,
                        session.date(),
                        session.time(),
                        description == null ? type.name() : description,
                        null,
                        null,
                        null,
                        null,
                        new EntriesApi.ActivityFields(
                                type.key(),
                                BigDecimal.valueOf(session.minutes()),
                                null,
                                session.distanceKm(),
                                kcal,
                                null,
                                type.id()),
                        null)),
                ChangeMeta.of(ChangeOrigin.COACH).withDescription("Logged " + type.name()));
        ObjectNode out = json.createObjectNode()
                .put("logged", true)
                .put("entryId", result.entries().getFirst().id().toString())
                .put("type", type.name());
        if (!type.burns()) {
            out.put("note", "Its type burns no energy, so it adds no calories.");
        }
        return out;
    }

    private ObjectNode proposed(UUID id) {
        return json.createObjectNode()
                .put("proposed", true)
                .put("proposalId", id.toString())
                .put("note", "Nothing is saved until they accept it in Train. Say so in a sentence.");
    }

    private SessionCategoryInput category(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw invalid("Give the category: its name, and whether it burns energy and counts as exercise.");
        }
        return new SessionCategoryInput(
                text(node, "name"),
                text(node, "icon"),
                text(node, "description"),
                node.path("burnsEnergy").isBoolean() ? node.get("burnsEnergy").booleanValue() : null,
                node.path("exercise").isBoolean() ? node.get("exercise").booleanValue() : null,
                text(node, "coachBrief"),
                false,
                null);
    }

    private SessionTypeInput type(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw invalid("Give the type: its name and what its sets record.");
        }
        List<SessionTypeTotalInput> totals = new ArrayList<>();
        Map<String, String> keysByName = new LinkedHashMap<>();
        for (JsonNode t : node.path("totals")) {
            String name = text(t, "name");
            totals.add(new SessionTypeTotalInput(
                    null,
                    name,
                    text(t, "unit"),
                    text(t, "from"),
                    text(t, "per"),
                    text(t, "report"),
                    text(t, "better")));
            if (name != null) {
                keysByName.put(name.strip().toLowerCase(java.util.Locale.ROOT), SessionRegistryWrites.slug(name));
            }
        }
        String headline = text(node, "headlineTotal");
        if (headline != null) {
            headline = keysByName.getOrDefault(headline.strip().toLowerCase(java.util.Locale.ROOT), headline);
        }
        return new SessionTypeInput(
                text(node, "name"),
                text(node, "icon"),
                strings(node.path("aliases")),
                strings(node.path("setRecords")),
                totals,
                headline,
                text(node, "better"),
                null,
                null,
                null);
    }

    private static ProposedSession session(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        try {
            String time = text(node, "time");
            return new ProposedSession(
                    LocalDate.parse(text(node, "date")),
                    time == null ? null : LocalTime.parse(time),
                    node.path("minutes").isNumber() ? node.get("minutes").intValue() : null,
                    decimal(node, "distanceKm"));
        } catch (RuntimeException e) {
            throw invalid("A session's date is YYYY-MM-DD and its time HH:MM.");
        }
    }

    private static List<String> strings(JsonNode node) {
        List<String> out = new ArrayList<>();
        node.forEach(n -> {
            if (n.isString() && !n.stringValue().isBlank()) {
                out.add(n.stringValue());
            }
        });
        return out;
    }

    private static ProposedTotal total(JsonNode node) {
        try {
            return new ProposedTotal(
                    text(node, "key"),
                    text(node, "name"),
                    text(node, "unit"),
                    text(node, "report"),
                    decimal(node, "value"),
                    LocalDate.parse(text(node, "date")));
        } catch (RuntimeException e) {
            throw invalid("A figure's date is YYYY-MM-DD.");
        }
    }

    /** A figure a page shows that isn't a session (FR-SRC-04), for {@code propose_sessions_from_page}. */
    public static Map<String, Object> totalObjectSchema() {
        return object(
                properties(
                        prop("key", string("The key of the type's total, from get_session_types, or a new key")),
                        prop("name", nullableString("For a total the type doesn't have yet, its name")),
                        prop("unit", nullableString("For a new total, its unit")),
                        prop(
                                "report",
                                nullableOneOf(
                                        "For a new total, how it's reported over a week: LATEST for a running"
                                                + " count, BEST for a best, SUM for an amount on that day",
                                        List.of("LATEST", "BEST", "SUM"))),
                        prop("value", number("The figure, as the page shows it")),
                        prop("date", string("YYYY-MM-DD, the day the page was read, today unless it says"))),
                List.of("key", "name", "unit", "report", "value", "date"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || !value.isString() || value.stringValue().isBlank() ? null : value.stringValue();
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || !value.isNumber() ? null : value.decimalValue();
    }

    private static ErrorResponseException invalid(String detail) {
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, detail);
    }
}
