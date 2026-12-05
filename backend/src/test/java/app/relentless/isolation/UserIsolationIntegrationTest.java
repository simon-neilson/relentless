package app.relentless.isolation;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.common.web.Problems;
import app.relentless.context.ai.ScriptedContextModel;
import app.relentless.isolation.ApiOperations.Operation;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.errors.AnthropicException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Proves, endpoint by endpoint, that one user can't reach another's data, and that nothing is
 * reachable without signing in (TEST-STRATEGY §5.2, SPEC D40). Both sweeps read the app's own
 * OpenAPI document, so a new endpoint is covered the day it's added, with no case to write.
 *
 * <p>The cross-user sweep: an owner fills their account through the API and reads every list, which
 * also warms any cache. Then another user calls every operation with the owner's ids in the path and
 * the body. It passes when no response carries the owner's ids or marker text, the owner's rows are
 * byte-for-byte unchanged, and none of the other user's rows points at the owner's.
 */
@Import(AiTestConfig.class)
class UserIsolationIntegrationTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Australia/Sydney");

    /** Operations anyone may call without signing in, and why. */
    private static final Map<String, String> PUBLIC = Map.ofEntries(
            Map.entry("POST /api/v1/auth/google", "signs in"),
            Map.entry("POST /api/v1/auth/apple", "signs in"),
            Map.entry("POST /api/v1/auth/login", "signs in"),
            Map.entry("POST /api/v1/auth/refresh", "takes a refresh token in its body"),
            Map.entry("POST /api/v1/auth/logout", "takes a refresh token in its body"),
            Map.entry("POST /api/v1/auth/web/google", "signs in on the web"),
            Map.entry("POST /api/v1/auth/web/refresh", "takes the refresh cookie"),
            Map.entry("POST /api/v1/auth/web/logout", "takes the refresh cookie"),
            Map.entry("GET /api/v1/auth/providers", "says which sign-in buttons to show"),
            Map.entry("GET /api/v1/auth/browser/{provider}/start", "sends the browser to sign in"),
            Map.entry("POST /api/v1/auth/browser/{provider}/callback", "the provider posts back"),
            Map.entry("POST /api/v1/auth/browser/sign-in", "signs in with a browser ticket"),
            Map.entry("POST /api/v1/auth/web/browser", "signs in on the web with a browser ticket"),
            Map.entry("GET /api/v1/auth/demo", "lists the demo profiles, which are made up"),
            Map.entry("POST /api/v1/auth/demo", "opens a demo account"),
            Map.entry("POST /api/v1/auth/web/demo", "opens a demo account on the web"),
            Map.entry("GET /api/v1/app/version", "says whether an app's build is up to date, before sign-in too"));

    /**
     * Operations the other user doesn't call: signing in and out is per account, not per record, and
     * deleting their own account or withdrawing their consents would leave nothing to test with.
     */
    private static final Set<String> NOT_SWEPT = Set.of(
            "POST /api/v1/auth/google",
            "POST /api/v1/auth/apple",
            "POST /api/v1/auth/login",
            "POST /api/v1/auth/refresh",
            "POST /api/v1/auth/logout",
            "POST /api/v1/auth/web/google",
            "POST /api/v1/auth/web/refresh",
            "POST /api/v1/auth/web/logout",
            "GET /api/v1/auth/providers",
            "GET /api/v1/auth/browser/{provider}/start",
            "POST /api/v1/auth/browser/{provider}/callback",
            "POST /api/v1/auth/browser/sign-in",
            "POST /api/v1/auth/web/browser",
            "GET /api/v1/auth/demo",
            "POST /api/v1/auth/demo",
            "POST /api/v1/auth/web/demo",
            "GET /api/v1/app/version",
            "GET /api/v1/auth/google/link",
            "POST /api/v1/auth/google/link",
            "GET /api/v1/auth/apple/link",
            "POST /api/v1/auth/apple/link",
            "DELETE /api/v1/me",
            "POST /api/v1/me/consents");

    /** At most this many ids are tried in one path parameter when a listing names them. */
    private static final int LISTED_IDS = 8;

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private RecordedClaudeGateway coachClaude;

    @Autowired
    private ScriptedContextModel contextClaude;

    /** Claude is unreachable throughout, so every AI endpoint takes its failure path quickly. */
    @BeforeEach
    void claudeIsUnreachable() {
        claude.reset();
        coachClaude.reset();
        claude.whenEmpty(() -> new AnthropicException("Claude is unreachable in this test"));
        coachClaude.whenEmpty(() -> new AnthropicException("Claude is unreachable in this test"));
        contextClaude.whenEmpty(
                () -> Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "Claude is unreachable in this test"));
    }

    @AfterEach
    void claudeIsBack() {
        contextClaude.whenEmpty(null);
        claude.reset();
        coachClaude.reset();
    }

    @Test
    void everyEndpointRefusesARequestWithoutAToken() {
        ApiOperations ops = operations();
        List<String> open = new ArrayList<>();

        for (Operation op : ops.all()) {
            if (PUBLIC.containsKey(op.toString())) {
                continue;
            }
            Map<String, String> path = new HashMap<>();
            for (String name : op.pathParams()) {
                path.put(name, ops.isUuid(op, name) ? UUID.randomUUID().toString() : "1");
            }
            Function<JsonNode, Object> leaf = leaf(UUID.randomUUID().toString());
            MvcTestResult result = call(op, uri(op, path, ops.requiredQuery(op, leaf)), null, ops.body(op, leaf));
            int status = result.getResponse().getStatus();
            if (status != 401) {
                open.add(op + " answered " + status);
            }
        }

        assertThat(open)
                .as("Every endpoint except the sign-in ones must answer 401 without a token")
                .isEmpty();
    }

    @Test
    void noUserCanReadOrChangeAnotherUsersData() {
        ApiOperations ops = operations();
        String ownerMark = "owner" + UUID.randomUUID().toString().substring(24);
        TestUser owner = Consents.consentedUser(api);
        seed(owner, ownerMark);
        Map<String, JsonNode> ownerListings = readEveryListing(ops, owner);
        Map<String, Set<String>> ownerValues = valuesByField(ownerListings.values());

        TestUser other = Consents.consentedUser(api);
        seed(other, "other" + UUID.randomUUID().toString().substring(24));
        Map<String, Set<String>> otherValues =
                valuesByField(readEveryListing(ops, other).values());

        Set<String> ownerIds = rowIds(owner.id());
        ownerIds.add(owner.id().toString());
        Map<String, String> before = snapshot(owner.id());

        List<String> leaks = new ArrayList<>();
        List<String> serverErrors = new ArrayList<>();
        Map<Integer, Integer> statuses = new TreeMap<>();
        int calls = 0;

        for (Operation op : ops.all()) {
            if (NOT_SWEPT.contains(op.toString())) {
                continue;
            }
            for (Map<String, String> path : attempts(ops, op, ownerListings, ownerValues, otherValues, ownerIds)) {
                // The owner's id goes in the body too, wherever the body takes an id.
                String bodyId = path.values().stream()
                        .filter(ownerIds::contains)
                        .findFirst()
                        .orElseGet(() -> ownerIds.iterator().next());
                Function<JsonNode, Object> leaf = leaf(bodyId);
                MvcTestResult result =
                        call(op, uri(op, path, ops.requiredQuery(op, leaf)), other.accessToken(), ops.body(op, leaf));
                calls++;
                int status = result.getResponse().getStatus();
                statuses.merge(status, 1, Integer::sum);
                if (status >= 500) {
                    serverErrors.add(op + " " + path + " answered " + status);
                }
                Set<String> sent = new LinkedHashSet<>(path.values());
                sent.add(bodyId);
                leaks.addAll(leaked(op + " " + path, body(result), ownerIds, sent, ownerMark));
            }
        }

        // Anything the sweep managed to attach to the other user's account would show up here.
        for (Map.Entry<String, JsonNode> listing : readEveryListing(ops, other).entrySet()) {
            leaks.addAll(leaked(
                    "GET " + listing.getKey() + " afterwards",
                    listing.getValue().toString(),
                    ownerIds,
                    Set.of(),
                    ownerMark));
        }

        System.out.printf(
                "Isolation sweep: %d calls as the other user, %d owner ids, statuses %s%n",
                calls, ownerIds.size(), statuses);
        serverErrors.forEach(error -> System.out.println("Isolation sweep, server error: " + error));

        assertThat(leaks)
                .as("Responses to the other user that carried the owner's data")
                .isEmpty();
        assertThat(referencesTo(other.id(), ownerIds))
                .as("The other user's rows that point at the owner's")
                .isEmpty();
        assertThat(snapshot(owner.id())).as("The owner's rows, after the sweep").isEqualTo(before);
        // The sweep only proves something if the other user stayed signed in and consented.
        assertThat(api.get("/api/v1/me", other.accessToken())).hasStatusOk();
        assertThat(api.get("/api/v1/context/sections", other.accessToken())).hasStatusOk();
        assertThat(statuses.getOrDefault(401, 0) + statuses.getOrDefault(403, 0))
                .as("Calls refused as signed out or unconsented, which test nothing")
                .isLessThan(calls / 10);
    }

    // --- Filling an account ---

    /** Fills an account through the API, with made-up data carrying {@code mark}. */
    private void seed(TestUser user, String mark) {
        String token = user.accessToken();
        String day = LocalDate.now(ZONE).minusDays(1).toString();

        expectOk(api.post("/api/v1/me/dataset/import", token, dataSet()));
        expectOk(api.post("/api/v1/context/sections", token, Map.of("title", mark + " section")));
        expectOk(api.post(
                "/api/v1/entries",
                token,
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind",
                                "FOOD",
                                "occurredOn",
                                day,
                                "description",
                                mark + " toast",
                                "food",
                                Map.of("kcal", 210))))));
        expectOk(api.post(
                "/api/v1/library/foods", token, Map.of("name", mark + " apple", "basis", "PER_PIECE", "kcal", 80)));
        expectOk(api.post(
                "/api/v1/library/activities",
                token,
                Map.of("name", mark + " walk", "basis", "PER_SESSION", "type", "walking", "typicalActiveKcal", 150)));
        expectOk(api.post(
                "/api/v1/reminders",
                token,
                Map.of("name", mark + " reminder", "days", List.of("MONDAY"), "minuteOfDay", 600)));
        expectOk(api.post(
                "/api/v1/overrides",
                token,
                Map.of("date", day, "metric", "STEPS", "mode", "REPLACE", "value", 5000, "reason", mark)));

        JsonNode category = expectOk(api.post(
                "/api/v1/session-categories",
                token,
                Map.of("name", mark + " category", "burnsEnergy", true, "exercise", true)));
        expectOk(api.post(
                "/api/v1/session-categories/" + named(category.get("categories"), mark + " category") + "/types",
                token,
                Map.of("name", mark + " type")));

        JsonNode exercise = expectOk(api.post(
                "/api/v1/exercises",
                token,
                Map.of("name", mark + " press", "equipment", "MACHINE", "weightRule", "AS_SHOWN", "weightStep", 2.5)));
        String workoutId = UUID.randomUUID().toString();
        expectOk(api.post(
                "/api/v1/workouts",
                token,
                Map.of(
                        "id",
                        workoutId,
                        "name",
                        mark + " session",
                        "startedAt",
                        Instant.now().toString())));
        JsonNode added = expectOk(api.post(
                "/api/v1/workouts/" + workoutId + "/exercises",
                token,
                Map.of("exerciseId", exercise.get("id").stringValue())));
        String workoutExerciseId = lastId(added, "exercises");
        expectOk(api.post(
                "/api/v1/workouts/" + workoutId + "/sets",
                token,
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "workoutExerciseId",
                        workoutExerciseId,
                        "setNo",
                        1,
                        "loadEntered",
                        40,
                        "reps",
                        8,
                        "notes",
                        mark)));
    }

    private JsonNode dataSet() {
        try (InputStream in = new ClassPathResource("dataset/format-1.json").getInputStream()) {
            return json.readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String named(JsonNode items, String name) {
        for (JsonNode item : items) {
            if (name.equals(item.path("name").asString(""))) {
                return item.get("id").stringValue();
            }
        }
        throw new AssertionError("Nothing called " + name);
    }

    private static String lastId(JsonNode node, String array) {
        JsonNode items = node.has(array) ? node.get(array) : node;
        JsonNode last = items.get(items.size() - 1);
        return last.get("id").stringValue();
    }

    private JsonNode expectOk(MvcTestResult result) {
        assertThat(result.getResponse().getStatus())
                .as("%s %s", result.getMvcResult().getRequest().getRequestURI(), api.text(result))
                .isBetween(200, 299);
        String text = api.text(result);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    // --- Reading ---

    /** Calls every GET that needs no path parameter, and keeps each JSON answer by path. */
    private Map<String, JsonNode> readEveryListing(ApiOperations ops, TestUser user) {
        Map<String, JsonNode> listings = new LinkedHashMap<>();
        for (Operation op : ops.all()) {
            if (!op.method().equals("get") || !op.pathParams().isEmpty()) {
                continue;
            }
            MvcTestResult result = call(
                    op,
                    uri(
                            op,
                            Map.of(),
                            ops.requiredQuery(op, leaf(UUID.randomUUID().toString()))),
                    user.accessToken(),
                    null);
            String text = body(result);
            if (result.getResponse().getStatus() < 300 && (text.startsWith("{") || text.startsWith("["))) {
                listings.put(op.path(), json.readTree(text));
            }
        }
        return listings;
    }

    /** Every scalar value in the documents, by the name of the field it's in. */
    private static Map<String, Set<String>> valuesByField(Iterable<JsonNode> documents) {
        Map<String, Set<String>> values = new HashMap<>();
        for (JsonNode document : documents) {
            collect(document, values);
        }
        return values;
    }

    private static void collect(JsonNode node, Map<String, Set<String>> values) {
        if (node.isObject()) {
            for (String name : node.propertyNames()) {
                JsonNode value = node.get(name);
                if (value.isValueNode() && !value.isNull()) {
                    values.computeIfAbsent(name, k -> new LinkedHashSet<>()).add(value.asString());
                } else {
                    collect(value, values);
                }
            }
        } else if (node.isArray()) {
            node.forEach(item -> collect(item, values));
        }
    }

    // --- Choosing what to try ---

    /**
     * The path parameter values to try for one operation, as the other user. An id parameter gets the
     * owner's ids that the listing above it names (the owner's entries for {@code /entries/{id}}), or
     * every id the owner has when no listing names any. With two parameters, the first is also tried
     * with the other user's own value, so a child of the owner's can't be reached through a parent of
     * their own.
     */
    private List<Map<String, String>> attempts(
            ApiOperations ops,
            Operation op,
            Map<String, JsonNode> ownerListings,
            Map<String, Set<String>> ownerValues,
            Map<String, Set<String>> otherValues,
            Set<String> ownerIds) {
        List<String> params = op.pathParams();
        if (params.isEmpty()) {
            return List.of(Map.of());
        }
        Map<String, List<String>> candidates = new LinkedHashMap<>();
        for (String name : params) {
            candidates.put(name, candidates(ops, op, name, ownerListings, ownerValues, ownerIds));
        }
        List<Map<String, String>> attempts = new ArrayList<>();
        for (int i = 0; i < params.size(); i++) {
            String varied = params.get(i);
            for (String value : candidates.get(varied)) {
                Map<String, String> path = new LinkedHashMap<>();
                for (String name : params) {
                    path.put(
                            name,
                            name.equals(varied) ? value : candidates.get(name).getFirst());
                }
                attempts.add(path);
            }
        }
        if (params.size() > 1) {
            String parent = params.getFirst();
            List<String> own = otherValues.getOrDefault(parent.equals("id") ? "id" : parent, Set.of()).stream()
                    .limit(3)
                    .toList();
            for (String value : own) {
                for (String child : candidates.get(params.get(1))) {
                    Map<String, String> path = new LinkedHashMap<>();
                    path.put(parent, value);
                    path.put(params.get(1), child);
                    for (String rest : params.subList(2, params.size())) {
                        path.put(rest, candidates.get(rest).getFirst());
                    }
                    attempts.add(path);
                }
            }
        }
        return attempts;
    }

    private List<String> candidates(
            ApiOperations ops,
            Operation op,
            String name,
            Map<String, JsonNode> ownerListings,
            Map<String, Set<String>> ownerValues,
            Set<String> ownerIds) {
        String prefix = op.path().substring(0, op.path().indexOf("{" + name + "}") - 1);
        if (ops.isUuid(op, name)) {
            JsonNode listing = ownerListings.get(prefix);
            if (listing != null) {
                Map<String, Set<String>> listed = valuesByField(List.of(listing));
                Set<String> named = new LinkedHashSet<>(listed.getOrDefault(name, Set.of()));
                if (name.equals("id") || name.endsWith("Id")) {
                    named.addAll(listed.getOrDefault("id", Set.of()));
                }
                List<String> owned = named.stream()
                        .filter(ownerIds::contains)
                        .limit(LISTED_IDS)
                        .toList();
                if (!owned.isEmpty()) {
                    return owned;
                }
            }
            return List.copyOf(ownerIds);
        }
        List<String> named =
                ownerValues.getOrDefault(name, Set.of()).stream().limit(3).toList();
        if (!named.isEmpty()) {
            return named;
        }
        JsonNode schema = ops.pathParamSchema(op, name);
        return List.of(String.valueOf(leaf(ownerIds.iterator().next()).apply(schema)));
    }

    /** Sample values for leaves, with {@code id} in every id field. */
    private static Function<JsonNode, Object> leaf(String id) {
        String day = LocalDate.now(ZONE).minusDays(1).toString();
        return schema -> {
            JsonNode values = schema.path("enum");
            if (values.isArray() && !values.isEmpty()) {
                for (JsonNode value : values) {
                    if (!value.isNull()) {
                        return value.asString();
                    }
                }
            }
            String type = ApiOperations.type(schema);
            if (type == null) {
                return "isolation";
            }
            return switch (type) {
                case "integer", "number" -> 1;
                case "boolean" -> false;
                case "null" -> null;
                case "string" ->
                    switch (schema.path("format").asString("")) {
                        case "uuid" -> id;
                        case "date" -> day;
                        case "date-time" -> Instant.now().toString();
                        case "time", "time-local", "partial-time" -> "08:00";
                        default -> "isolation";
                    };
                default -> "isolation";
            };
        };
    }

    // --- Checking ---

    /** The owner's ids and marker text in a response, except the ids the request itself sent. */
    private static List<String> leaked(String what, String text, Set<String> ownerIds, Set<String> sent, String mark) {
        List<String> found = new ArrayList<>();
        if (text.contains(mark)) {
            found.add(what + " returned the owner's text");
        }
        for (String id : ownerIds) {
            if (!sent.contains(id) && text.contains(id)) {
                found.add(what + " returned the owner's id " + id);
            }
        }
        return found;
    }

    /** The tables of user data: every table in the app schema with a user_id column. */
    private static List<String> userTables(JdbcTemplate jdbc) {
        return jdbc.queryForList(
                "select table_name from information_schema.columns where table_schema = 'app' and column_name = 'user_id'"
                        + " and table_name in (select table_name from information_schema.tables"
                        + " where table_schema = 'app' and table_type = 'BASE TABLE') order by table_name",
                String.class);
    }

    private static List<String> uuidColumns(JdbcTemplate jdbc, String table) {
        return jdbc.queryForList(
                "select column_name from information_schema.columns where table_schema = 'app' and table_name = ?"
                        + " and data_type = 'uuid' and column_name <> 'user_id'",
                String.class,
                table);
    }

    /** The ids of every row the user owns. */
    private static Set<String> rowIds(UUID user) {
        JdbcTemplate jdbc = ownerJdbc();
        Set<String> ids = new LinkedHashSet<>();
        for (String table : userTables(jdbc)) {
            if (uuidColumns(jdbc, table).contains("id")) {
                ids.addAll(jdbc.queryForList(
                        "select id::text from app." + table + " where user_id = ?", String.class, user));
            }
        }
        return ids;
    }

    /** A fingerprint of each table's rows for the user. */
    private static Map<String, String> snapshot(UUID user) {
        JdbcTemplate jdbc = ownerJdbc();
        Map<String, String> fingerprints = new TreeMap<>();
        for (String table : userTables(jdbc)) {
            fingerprints.put(
                    table,
                    jdbc.queryForObject(
                            "select count(*) || ':' || coalesce(md5(string_agg(t::text, '|' order by t::text)), '')"
                                    + " from app." + table + " t where user_id = ?",
                            String.class,
                            user));
        }
        return fingerprints;
    }

    /** The user's rows that hold any of the given ids, in any uuid column. */
    private static List<String> referencesTo(UUID user, Set<String> ids) {
        JdbcTemplate jdbc = ownerJdbc();
        List<String> found = new ArrayList<>();
        for (String table : userTables(jdbc)) {
            for (String column : uuidColumns(jdbc, table)) {
                for (String value : jdbc.queryForList(
                        "select " + column + "::text from app." + table + " where user_id = ? and " + column
                                + " is not null",
                        String.class,
                        user)) {
                    if (ids.contains(value)) {
                        found.add(table + "." + column + " = " + value);
                    }
                }
            }
        }
        return found;
    }

    // --- Calling ---

    private ApiOperations operations() {
        return new ApiOperations(api.body(api.get("/v3/api-docs", null)));
    }

    private static String uri(Operation op, Map<String, String> path, Map<String, String> query) {
        String uri = op.path();
        for (Map.Entry<String, String> param : path.entrySet()) {
            uri = uri.replace("{" + param.getKey() + "}", URLEncoder.encode(param.getValue(), StandardCharsets.UTF_8));
        }
        if (!query.isEmpty()) {
            uri += query.entrySet().stream()
                    .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                    .collect(Collectors.joining("&", "?", ""));
        }
        return uri;
    }

    private MvcTestResult call(Operation op, String uri, String token, Object body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(
                        HttpMethod.valueOf(op.method().toUpperCase(Locale.ROOT)))
                .uri(uri);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(body instanceof String text ? text : json.writeValueAsString(body));
        }
        return request.exchange();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
