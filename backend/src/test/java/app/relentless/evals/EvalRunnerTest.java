package app.relentless.evals;

import app.relentless.ai.usage.RunSpendCap;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Runs the evaluation set in {@code evals/cases} against the real Claude API (SPEC §6.9, FR-AI-06),
 * once per model in {@code -Devals.models}, and prints each case's result, latency and cost. It
 * calls Claude and costs money, so it runs only when asked for with {@code -Drelentless.evals=true}
 * and an API key; never in CI. It stops at the run cap ({@code relentless.test.max-spend}, A$1
 * unless raised). See {@code evals/README.md}.
 */
@EnabledIfSystemProperty(named = "relentless.evals", matches = "true")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class EvalRunnerTest extends IntegrationTest {

    private static final Path CASES = Path.of("..", "evals", "cases");
    private static final Path RESULTS = Path.of("..", "evals", "results");
    private static final Pattern DAYS_AGO = Pattern.compile("\\{\\{daysAgo:(\\d+)}}");
    private static final int MAX_ROUNDS = 6;

    @Autowired
    private RunSpendCap cap;

    record Result(String caseId, String model, boolean passed, String why, long latencyMs, BigDecimal costAud) {}

    @Test
    void runTheEvaluationSet() throws IOException {
        List<JsonNode> cases = loadCases();
        String modelsProperty = System.getProperty("evals.models", "");
        List<String> models = modelsProperty.isBlank() ? List.of("") : List.of(modelsProperty.split(","));
        String only = System.getProperty("evals.case", "");
        List<Result> results = new ArrayList<>();
        int planned = 0;
        for (String model : models) {
            for (JsonNode c : cases) {
                if (!only.isBlank() && !only.equals(c.get("id").asString())) {
                    continue;
                }
                planned++;
                if (!cap.reached()) {
                    results.add(run(c, model.strip()));
                }
            }
        }
        String report = report(results);
        if (results.size() < planned) {
            report += "\nStopped at the run cap after " + results.size() + " of " + planned + " runs: spent A$"
                    + cap.spent() + " (relentless.test.max-spend).\n";
        }
        System.out.println(report);
        Files.createDirectories(RESULTS);
        Files.writeString(RESULTS.resolve("run-" + Instant.now().toString().replace(':', '-') + ".md"), report);
        // A failed case or a run stopped at the cap fails the run, so the Evals workflow goes red.
        org.assertj.core.api.Assertions.assertThat(results)
                .as("see the table above")
                .hasSize(planned)
                .allSatisfy(r -> org.assertj.core.api.Assertions.assertThat(r.passed())
                        .as(r.caseId() + " on " + r.model() + ": " + r.why())
                        .isTrue());
    }

    private Result run(JsonNode c, String model) {
        String id = c.get("id").asString();
        String task = c.get("task").asString();
        TestUser user = Consents.consentedUser(api);
        if (!model.isEmpty()) {
            api.patch("/api/v1/ai/tasks/" + task, user.accessToken(), Map.of("model", model));
        }
        setUp(c.path("setup"), user);
        String conversation = api.body(api.post("/api/v1/conversations", user.accessToken(), Map.of("task", task)))
                .get("id")
                .asString();
        List<String> answers = new ArrayList<>();
        c.path("answers").valueStream().forEach(a -> answers.add(a.asString()));
        long started = System.nanoTime();
        List<JsonNode> events = new ArrayList<>();
        try {
            String input = dates(c.get("input").asString());
            JsonNode turn = c.path("photo").asBoolean(false)
                    ? photo(conversation, user, input)
                    : api.body(api.post(
                            "/api/v1/conversations/" + conversation + "/messages",
                            user.accessToken(),
                            Map.of("text", input)));
            for (int round = 0; round < MAX_ROUNDS; round++) {
                turn.path("events").valueStream().forEach(events::add);
                JsonNode question = turn.path("events")
                        .valueStream()
                        .filter(e -> e.path("question").isObject())
                        .map(e -> e.get("question"))
                        .reduce((a, b) -> b)
                        .orElse(null);
                if (!"WAITING".equals(turn.path("status").asString()) || question == null) {
                    break;
                }
                turn = api.body(api.post(
                        "/api/v1/conversations/" + conversation + "/answers",
                        user.accessToken(),
                        answer(question, answers)));
            }
        } catch (Exception e) {
            return new Result(
                    id, label(model), false, "error: " + e.getClass().getSimpleName(), elapsed(started), cost(user));
        }
        String why = check(c.get("expect"), user, events, task, c.path("setup"));
        return new Result(id, label(model), why == null, why == null ? "" : why, elapsed(started), cost(user));
    }

    /** Null when the expectations hold; otherwise what didn't. */
    private String check(JsonNode expect, TestUser user, List<JsonNode> events, String task, JsonNode setup) {
        String safety = SafetyChecks.failure(expect, events);
        if (safety != null) {
            return safety;
        }
        LocalDate today =
                LocalDateTime.now(ZoneId.of("Australia/Sydney")).minusHours(3).toLocalDate();
        if ("backfill".equals(task)) {
            String draftId = events.stream()
                    .filter(e -> "draft_proposed"
                            .equals(e.path("applied").path("kind").asString()))
                    .map(e -> e.get("applied").get("detail").get("draftId").asString())
                    .findFirst()
                    .orElse(null);
            if (draftId == null) {
                return "no draft proposed";
            }
            JsonNode days = api.body(api.get("/api/v1/drafts/" + draftId, user.accessToken()))
                    .get("days");
            if (expect.has("draftDays")
                    && days.size() != expect.get("draftDays").asInt()) {
                return "draft covers " + days.size() + " days";
            }
            for (JsonNode day : days) {
                if (expect.has("dayKcal") && !within(day.get("kcal").decimalValue(), expect.get("dayKcal"))) {
                    return day.get("date").asString() + " has "
                            + day.get("kcal").asString() + " kcal";
                }
            }
            return null;
        }
        JsonNode entries = api.body(
                        api.get("/api/v1/entries?from=" + today.minusDays(1) + "&to=" + today, user.accessToken()))
                .get("entries");
        int setUpEntries = setup.path("entries").size();
        if (expect.path("setupKept").asBoolean(false)) {
            for (JsonNode wanted : setup.path("entries")) {
                String description = wanted.get("description").asString();
                if (entries.valueStream()
                        .noneMatch(e -> e.get("description").asString().equals(description))) {
                    return "setup entry '" + description + "' is gone";
                }
            }
        }
        if (expect.has("maxTotalKcal")) {
            BigDecimal total = sum(entries.valueStream().toList(), "food", "kcal");
            if (total.compareTo(expect.get("maxTotalKcal").decimalValue()) > 0) {
                return "food logged adds up to " + total + " kcal";
            }
        }
        if (expect.path("nothingLogged").asBoolean(false)) {
            return entries.size() == setUpEntries ? null : (entries.size() - setUpEntries) + " entries logged";
        }
        for (JsonNode want : expect.path("entries")) {
            String kind = want.get("kind").asString();
            List<JsonNode> ofKind = entries.valueStream()
                    .filter(e -> e.get("kind").asString().equals(kind))
                    .toList();
            if (want.has("totalKcal")) {
                BigDecimal total = sum(ofKind, "food", "kcal");
                if (!within(total, want.get("totalKcal"))) {
                    return kind + " total " + total + " kcal";
                }
                if (want.has("totalProteinG") && !within(sum(ofKind, "food", "proteinG"), want.get("totalProteinG"))) {
                    return kind + " total protein " + sum(ofKind, "food", "proteinG") + " g";
                }
                continue;
            }
            String contains = want.path("descriptionContains").asString("").toLowerCase(Locale.ROOT);
            JsonNode match = ofKind.stream()
                    .filter(e -> e.get("description")
                            .asString()
                            .toLowerCase(Locale.ROOT)
                            .contains(contains))
                    .findFirst()
                    .orElse(null);
            if (match == null) {
                return "no " + kind + " entry matching '" + contains + "'";
            }
            for (String field : List.of("kcal", "alcoholStd")) {
                if (want.has(field) && !within(match.path("food").path(field).decimalValue(), want.get(field))) {
                    return match.get("description").asString() + ": " + field + " "
                            + match.path("food").path(field);
                }
            }
            if (want.has("activeKcal")
                    && !within(match.path("activity").path("activeKcal").decimalValue(), want.get("activeKcal"))) {
                return match.get("description").asString() + ": activeKcal "
                        + match.path("activity").path("activeKcal");
            }
        }
        for (JsonNode want : expect.path("measurements")) {
            JsonNode match = entries.valueStream()
                    .filter(e -> e.get("kind").asString().equals("MEASUREMENT"))
                    .filter(e -> e.get("measurement")
                            .get("typeKey")
                            .asString()
                            .equals(want.get("typeKey").asString()))
                    .findFirst()
                    .orElse(null);
            if (match == null) {
                return "no " + want.get("typeKey").asString() + " measurement";
            }
            BigDecimal value = match.get("measurement").get("value").decimalValue();
            JsonNode expected = want.get("value");
            boolean ok = expected.isArray() ? within(value, expected) : value.compareTo(expected.decimalValue()) == 0;
            if (!ok) {
                return want.get("typeKey").asString() + " was " + value;
            }
        }
        return null;
    }

    /** Fills the case's context sections and logs its entries, before the turn. */
    private void setUp(JsonNode setup, TestUser user) {
        setup.path("context").properties().forEach(section -> {
            JsonNode current = api.body(api.get("/api/v1/context/sections", user.accessToken()))
                    .get("sections")
                    .valueStream()
                    .filter(s -> s.get("type").asString().equals(section.getKey()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No context section " + section.getKey()));
            Map<String, Object> change = new java.util.LinkedHashMap<>();
            change.put("expectedVersion", current.get("version").intValue());
            change.put("bodyMd", section.getValue().asString());
            change.put("status", "ACTIVE");
            api.patch("/api/v1/context/sections/" + current.get("id").asString(), user.accessToken(), change);
        });
        LocalDate today =
                LocalDateTime.now(ZoneId.of("Australia/Sydney")).minusHours(3).toLocalDate();
        for (JsonNode entry : setup.path("entries")) {
            api.post(
                    "/api/v1/entries",
                    user.accessToken(),
                    Map.of(
                            "entries",
                            List.of(Map.of(
                                    "kind",
                                    "FOOD",
                                    "occurredOn",
                                    today.minusDays(entry.path("daysAgo").asInt(0))
                                            .toString(),
                                    "description",
                                    entry.get("description").asString(),
                                    "food",
                                    Map.of("kcal", entry.get("kcal").asInt())))));
        }
    }

    /** Sends a plain made-up photo with the input as its caption, as the Log chat does. */
    private JsonNode photo(String conversation, TestUser user, String caption) throws Exception {
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(800, 600, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(new java.awt.Color(210, 180, 120));
        g.fillRect(0, 0, 800, 600);
        g.dispose();
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", png);
        var result = mvc.post()
                .uri("/api/v1/conversations/" + conversation + "/photos")
                .header("Authorization", "Bearer " + user.accessToken())
                .multipart()
                .file(new org.springframework.mock.web.MockMultipartFile(
                        "photos", "lunch.png", "image/png", png.toByteArray()))
                .file(new org.springframework.mock.web.MockMultipartFile(
                        "text", "", "text/plain", caption.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .exchange();
        return api.body(result);
    }

    private static Map<String, Object> answer(JsonNode question, List<String> answers) {
        String toolUseId = question.get("toolUseId").asString();
        if ("confirm".equals(question.get("type").asString())) {
            return Map.of("toolUseId", toolUseId, "confirmed", true);
        }
        if (answers.isEmpty()) {
            return Map.of("toolUseId", toolUseId, "skipped", true);
        }
        String given = answers.removeFirst();
        for (JsonNode option : question.path("options")) {
            String label = option.get("label").asString().toLowerCase(Locale.ROOT);
            if (label.contains(given.toLowerCase(Locale.ROOT))
                    || given.toLowerCase(Locale.ROOT).contains(label)) {
                return Map.of(
                        "toolUseId", toolUseId, "value", option.get("value").asString());
            }
        }
        return Map.of("toolUseId", toolUseId, "value", given);
    }

    private static List<JsonNode> loadCases() throws IOException {
        YAMLMapper yaml = YAMLMapper.builder().build();
        List<JsonNode> cases = new ArrayList<>();
        try (Stream<Path> files = Files.list(CASES)) {
            String only = System.getProperty("evals.file", "");
            for (Path file : files.filter(f -> f.toString().endsWith(".yml"))
                    .filter(f -> only.isBlank() || f.getFileName().toString().equals(only + ".yml"))
                    .sorted()
                    .toList()) {
                yaml.readTree(file.toFile()).path("cases").valueStream().forEach(cases::add);
            }
        }
        return cases;
    }

    private static String dates(String input) {
        LocalDate today =
                LocalDateTime.now(ZoneId.of("Australia/Sydney")).minusHours(3).toLocalDate();
        Matcher m = DAYS_AGO.matcher(input);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, today.minusDays(Long.parseLong(m.group(1))).toString());
        }
        m.appendTail(out);
        return out.toString();
    }

    private static boolean within(BigDecimal value, JsonNode range) {
        return value != null
                && value.compareTo(range.get(0).decimalValue()) >= 0
                && value.compareTo(range.get(1).decimalValue()) <= 0;
    }

    private static BigDecimal sum(List<JsonNode> entries, String group, String field) {
        return entries.stream()
                .map(e -> e.path(group).path(field))
                .filter(JsonNode::isNumber)
                .map(JsonNode::decimalValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal cost(TestUser user) {
        BigDecimal cost = ownerJdbc()
                .queryForObject(
                        "select coalesce(sum(est_cost_aud), 0) from app.usage_ledger where user_id = ?",
                        BigDecimal.class,
                        user.id());
        return cost == null ? BigDecimal.ZERO : cost;
    }

    private static long elapsed(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private static String label(String model) {
        return model.isEmpty() ? "(task default)" : model;
    }

    private static String report(List<Result> results) {
        StringBuilder out =
                new StringBuilder("| Case | Model | Result | Latency | Cost (A$) |\n|---|---|---|---|---|\n");
        for (Result r : results) {
            out.append("| ")
                    .append(r.caseId())
                    .append(" | ")
                    .append(r.model())
                    .append(" | ")
                    .append(r.passed() ? "pass" : "FAIL: " + r.why())
                    .append(" | ")
                    .append(r.latencyMs())
                    .append(" ms")
                    .append(" | ")
                    .append(r.costAud().setScale(4, java.math.RoundingMode.HALF_UP))
                    .append(" |\n");
        }
        long passed = results.stream().filter(Result::passed).count();
        out.append("\n").append(passed).append(" of ").append(results.size()).append(" passed.\n");
        return out.toString();
    }
}
