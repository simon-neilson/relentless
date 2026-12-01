package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.coach.CoachTask;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.RunNotes;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The fat and muscle analysis of body photos end to end (FR-PHOTO-12), with made-up bodies and figures. */
@Import({BodyPhotoAnalysisIntegrationTest.FakeModel.class, AiTestConfig.class})
class BodyPhotoAnalysisIntegrationTest extends IntegrationTest {

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private List<CoachTool> tools;

    @Autowired
    private JsonMapper json;

    @AfterEach
    void forgetRecordings() {
        claude.reset();
    }

    @TestConfiguration
    static class FakeModel {
        @Bean
        @Primary
        PoseModels fakePoseModels() {
            return new PoseModels(new BodyPhotoProperties(null)) {
                @Override
                PoseLandmarker open() {
                    return new FakeLandmarker();
                }
            };
        }
    }

    @Test
    void twoPhotosAreComparedForFatAndMuscleOnceAndTheReadingIsKept() throws Exception {
        TestUser user = agreedUser();
        LocalDate start = LocalDate.now().minusDays(28);
        String first = save(user, "FRONT", 0.085, start);
        String second = save(user, "FRONT", 0.075, LocalDate.now());
        weight(user, start, 84.0);
        weight(user, LocalDate.now(), 82.6);
        claude.reset();
        claude.enqueue("bodyphoto/analysis_recomp");

        JsonNode result = analyse(user, second, first);

        assertThat(result.get("status").asString()).isEqualTo("READY");
        assertThat(result.get("photoId").asString()).isEqualTo(second);
        assertThat(result.get("comparedWith").asString()).isEqualTo(first);
        JsonNode analysis = result.get("analysis");
        assertThat(analysis.get("verdict").asString()).isEqualTo("RECOMPOSITION");
        assertThat(analysis.get("daysApart").asInt()).isEqualTo(28);
        assertThat(analysis.get("reused").asBoolean()).isFalse();
        // A whole, square-on photo still caps every confidence at 0.9: a photo isn't a scan.
        assertThat(analysis.get("qualityCap").asDouble()).isEqualTo(0.9);
        assertThat(analysis.get("confidence").asDouble()).isEqualTo(0.9);
        // Every region, in order, and only the regions the API knows.
        assertThat(analysis.get("regions").findValuesAsString("region"))
                .containsExactly("shoulders", "chest", "arms", "back", "waist", "hips", "legs");
        JsonNode waist = analysis.get("regions").get(4);
        assertThat(waist.get("fat").asString()).isEqualTo("LESS");
        assertThat(waist.get("confidence").asDouble()).isEqualTo(0.9);
        assertThat(analysis.get("regions").get(3).get("visible").asBoolean()).isFalse();
        assertThat(analysis.get("earlierBodyFat").get("low").asDouble()).isEqualTo(21.0);
        assertThat(analysis.get("laterBodyFat").get("high").asDouble()).isEqualTo(22.0);
        assertThat(analysis.get("limits").valueStream().map(JsonNode::asString)).containsExactly("LIGHTING");
        // Kilograms are the server's sums: 23 % of 84 kg, then 20 % of 82.6 kg.
        JsonNode composition = analysis.get("composition");
        assertThat(composition.get("weightChangeKg").asDouble()).isEqualTo(-1.4);
        assertThat(composition.get("fatChangeKg").asDouble()).isEqualTo(-2.8);
        assertThat(composition.get("leanChangeKg").asDouble()).isEqualTo(1.4);
        assertThat(composition.get("plusMinusKg").asDouble()).isEqualTo(1.7);

        // Claude saw both processed images, earlier first, with the figures and the weights.
        var request = claude.requests().getFirst();
        var blocks =
                request.messages().getFirst().content().contentBlockParams().orElseThrow();
        assertThat(blocks.stream().filter(b -> b.isImage()).count()).isEqualTo(2);
        String text = blocks.getFirst().asText().text();
        assertThat(text).contains("Pose: front.", "Days between A and B: 28", "logged weight: 84", "waist width");
        var seen = ImageIO.read(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder()
                .decode(blocks.stream()
                        .filter(b -> b.isImage())
                        .findFirst()
                        .orElseThrow()
                        .asImage()
                        .source()
                        .asBase64()
                        .data())));
        assertThat(seen.getWidth()).isEqualTo(BodyPhotoProcessor.OUT_WIDTH);

        // Asked again, in either order: kept, and no second call.
        JsonNode again = analyse(user, first, second);
        assertThat(again.get("analysis").get("reused").asBoolean()).isTrue();
        assertThat(again.get("analysis").get("verdict").asString()).isEqualTo("RECOMPOSITION");
        assertThat(claude.requests()).hasSize(1);

        // Kept encrypted, and the call is in the usage ledger.
        String reading = ownerJdbc()
                .queryForObject(
                        "select reading from app.body_photo_analysis where photo_id = ?::uuid", String.class, second);
        assertThat(reading).doesNotContain("RECOMPOSITION").doesNotContain("waist");
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.usage_ledger where user_id = ?::uuid and task = 'body_photo_analysis'",
                                Integer.class,
                                user.id().toString()))
                .isEqualTo(1);

        // The coach reads the kept analysis with the photos.
        CoachTool get = tool("get_body_photos");
        ToolResult photos = get.call(call(user, json.createObjectNode()));
        JsonNode later = null;
        for (JsonNode p : photos.content().get("photos")) {
            if (p.get("id").asString().equals(second)) {
                later = p;
            }
        }
        assertThat(later).isNotNull();
        assertThat(later.get("analysis").get("verdict").asString()).isEqualTo("RECOMPOSITION");
        // Regions it can't see are left out for the coach.
        assertThat(later.get("analysis").get("regions").findValuesAsString("region"))
                .doesNotContain("back");

        // Erasing either photo erases its analyses.
        assertThat(api.delete("/api/v1/body-photos/" + first + "/erase", user.accessToken(), null))
                .hasStatusOk();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.body_photo_analysis where user_id = ?::uuid",
                                Integer.class,
                                user.id().toString()))
                .isZero();
    }

    @Test
    void oneHalfTurnedPhotoOnItsOwnGetsABodyFatRangeAndALowerCap() throws Exception {
        TestUser user = agreedUser();
        String id = add(user, 0.45, LocalDate.now());
        claude.reset();
        claude.enqueue("bodyphoto/analysis_recomp");

        JsonNode analysis = analyse(user, id, null).get("analysis");

        assertThat(analysis.get("earlierOn").isNull()).isTrue();
        assertThat(analysis.get("earlierBodyFat").isNull()).isTrue();
        assertThat(analysis.get("laterBodyFat").get("low").asDouble()).isEqualTo(18.0);
        // One photo has nothing to compare with.
        assertThat(analysis.get("verdict").asString()).isEqualTo("NO_CLEAR_CHANGE");
        assertThat(analysis.get("composition").isNull()).isTrue();
        assertThat(analysis.get("regions").findValuesAsString("fat")).containsOnly("UNKNOWN");
        // Half turned: its pose confidence caps every reading below the usual 0.9.
        double cap = analysis.get("qualityCap").asDouble();
        assertThat(cap).isLessThan(0.9);
        assertThat(analysis.get("limits").valueStream().map(JsonNode::asString)).contains("POSE");
        for (JsonNode r : analysis.get("regions")) {
            assertThat(r.get("confidence").asDouble()).isLessThanOrEqualTo(cap);
        }
        String text =
                claude.requests().getFirst().messages().getFirst().content().toString();
        assertThat(text).contains("pose confidence");
    }

    @Test
    void whenTheTaskIsOffNothingIsSentAndTheAppIsToldWhy() throws Exception {
        TestUser user = agreedUser();
        String first = save(user, "FRONT", 0.085, LocalDate.now().minusDays(14));
        String second = save(user, "FRONT", 0.08, LocalDate.now());
        assertThat(api.patch("/api/v1/ai/tasks/body_photo_analysis", user.accessToken(), Map.of("enabled", false)))
                .hasStatusOk();
        claude.reset();

        JsonNode result = analyse(user, second, first);

        assertThat(result.get("status").asString()).isEqualTo("OFF");
        assertThat(result.get("analysis").isNull()).isTrue();
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void onlyPhotosOfTheSamePoseAreCompared() throws Exception {
        TestUser user = agreedUser();
        String front = save(user, "FRONT", 0.085, LocalDate.now());
        String side = save(user, "SIDE", 0.085, LocalDate.now());

        assertThat(api.post(
                        "/api/v1/body-photos/analysis",
                        user.accessToken(),
                        Map.of("photoId", front, "comparedWith", side)))
                .hasStatus(400);
    }

    // --- Helpers ---

    private JsonNode analyse(TestUser user, String photoId, String comparedWith) {
        Map<String, Object> body = comparedWith == null
                ? Map.of("photoId", photoId)
                : Map.of("photoId", photoId, "comparedWith", comparedWith);
        MvcTestResult result = api.post("/api/v1/body-photos/analysis", user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private void weight(TestUser user, LocalDate day, double kg) {
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        day.toString(),
                                        "measurement",
                                        Map.of("typeKey", "weight", "value", kg, "unit", "kg"))))))
                .hasStatus(201);
    }

    private CoachTool tool(String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    private ToolCall call(TestUser user, JsonNode input) {
        return new ToolCall(
                user.id(), CoachTask.ASK, input, LocalDate.now(), ZoneId.of("UTC"), UUID.randomUUID(), new RunNotes());
    }

    private TestUser agreedUser() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put("/api/v1/body-photos/consent", user.accessToken(), Map.of("version", 1)))
                .hasStatusOk();
        return user;
    }

    private String save(TestUser user, String pose, double waistHalf, LocalDate day) throws Exception {
        claude.enqueue("bodyphoto/check_ok");
        FakeLandmarker.turn = pose.equals("SIDE") ? 0.15 : 1;
        MvcTestResult processed;
        try {
            processed = mvc.post()
                    .uri("/api/v1/body-photos/process")
                    .header("Authorization", "Bearer " + user.accessToken())
                    .multipart()
                    .file(new MockMultipartFile(
                            "photo",
                            "photo.png",
                            "image/png",
                            png(SyntheticBody.draw(1200, 1600, 600, 150, 1300, waistHalf))))
                    .file(new MockMultipartFile("pose", "", "text/plain", pose.getBytes()))
                    .exchange();
        } finally {
            FakeLandmarker.turn = 1;
        }
        assertThat(processed).hasStatusOk();
        String token = api.body(processed).get("token").asString();
        MvcTestResult saved = api.post(
                "/api/v1/body-photos", user.accessToken(), Map.of("token", token, "occurredOn", day.toString()));
        assertThat(saved).hasStatus(201);
        return api.body(saved).get("photo").get("id").asString();
    }

    /** Adds a photo from the gallery, turned by {@code turn} (1 square on, 0.45 half turned). */
    private String add(TestUser user, double turn, LocalDate day) throws Exception {
        claude.enqueue("bodyphoto/check_ok");
        FakeLandmarker.turn = turn;
        try {
            MvcTestResult added = mvc.post()
                    .uri("/api/v1/body-photos/add")
                    .header("Authorization", "Bearer " + user.accessToken())
                    .multipart()
                    .file(new MockMultipartFile(
                            "photo",
                            "photo.png",
                            "image/png",
                            png(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085))))
                    .file(new MockMultipartFile(
                            "occurredOn", "", "text/plain", day.toString().getBytes()))
                    .exchange();
            assertThat(added).hasStatus(201);
            return api.body(added).get("photo").get("id").asString();
        } finally {
            FakeLandmarker.turn = 1;
        }
    }

    private static byte[] png(java.awt.image.BufferedImage image) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
