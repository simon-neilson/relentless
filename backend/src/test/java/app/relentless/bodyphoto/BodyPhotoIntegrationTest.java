package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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

/** Body photos end to end (SPEC §4.17), with a stand-in for the pose model and a made-up body. */
@Import({BodyPhotoIntegrationTest.FakeModel.class, AiTestConfig.class})
class BodyPhotoIntegrationTest extends IntegrationTest {

    @Autowired
    private RecordedClaude claude;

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
    void nothingIsProcessedWithoutTheBodyPhotoConsent() throws Exception {
        TestUser user = Consents.consentedUser(api);

        assertThat(api.body(api.get("/api/v1/body-photos/consent", user.accessToken()))
                        .get("current")
                        .asBoolean())
                .isFalse();
        assertThat(process(user, "FRONT", 0.085)).hasStatus(403);
        // It isn't one of the first-run consents, so onboarding doesn't ask for it.
        JsonNode consents = api.body(api.get("/api/v1/me/consents", user.accessToken()));
        assertThat(consents.get("complete").asBoolean()).isTrue();
        assertThat(consents.get("consents").findValuesAsString("kind")).doesNotContain("BODY_PHOTOS");
    }

    @Test
    void aPhotoIsProcessedSavedAndTreatedLikeALogEntry() throws Exception {
        TestUser user = agreedUser();

        MvcTestResult processed = process(user, "FRONT", 0.085);
        assertThat(processed).hasStatusOk();
        JsonNode preview = api.body(processed);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                java.util.Base64.getDecoder().decode(preview.get("image").asString())));
        assertThat(image.getWidth()).isEqualTo(BodyPhotoProcessor.OUT_WIDTH);
        assertThat(level(preview, "waist").get("ratio").asDouble()).isBetween(0.16, 0.18);

        LocalDate day = LocalDate.now().minusDays(1);
        MvcTestResult saved = api.post(
                "/api/v1/body-photos",
                user.accessToken(),
                Map.of("token", preview.get("token").asString(), "occurredOn", day.toString(), "note", "morning"));
        assertThat(saved).hasStatus(201);
        String id = api.body(saved).get("photo").get("id").asString();

        // Stored encrypted: neither the image nor the figures are readable in the database.
        Map<String, Object> row =
                ownerJdbc().queryForMap("select image, figures from app.body_photo where id = ?::uuid", id);
        byte[] stored = (byte[]) row.get("image");
        assertThat(stored[0]).isIn((byte) 1, (byte) 2);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("PNG");
        assertThat((String) row.get("figures")).matches("(?s)v[12]\\..*").doesNotContain("waist");

        // Listed by day, with its image.
        JsonNode list = api.body(api.get("/api/v1/body-photos?from=" + day + "&to=" + day, user.accessToken()));
        assertThat(list.get("photos")).hasSize(1);
        // The photos screen asks for everything, a span of two centuries.
        JsonNode everything =
                api.body(api.get("/api/v1/body-photos?from=1900-01-01&to=2100-12-31", user.accessToken()));
        assertThat(everything.get("photos")).hasSize(1);
        assertThat(api.get("/api/v1/body-photos?from=" + day + "&to=" + day.minusDays(1), user.accessToken()))
                .hasStatus(400);
        MvcTestResult png = api.get("/api/v1/body-photos/" + id + "/image", user.accessToken());
        assertThat(png).hasStatusOk().hasContentType("image/png");
        assertThat(png.getResponse().getHeader("Cache-Control")).contains("no-store");
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.audit_event where user_id = ?::uuid and action = 'BODY_PHOTO_VIEWED'",
                                Integer.class,
                                user.id().toString()))
                .isEqualTo(1);

        // Edited, deleted with undo, and restored.
        MvcTestResult edited = api.patch("/api/v1/body-photos/" + id, user.accessToken(), Map.of("pose", "BACK"));
        assertThat(api.body(edited).get("photo").get("pose").asString()).isEqualTo("BACK");
        String deleteChange = api.body(api.delete("/api/v1/body-photos/" + id, user.accessToken(), null))
                .get("changesetId")
                .asString();
        assertThat(api.body(api.get("/api/v1/body-photos/" + id, user.accessToken()))
                        .get("deleted")
                        .asBoolean())
                .isTrue();
        assertThat(api.post("/api/v1/changesets/" + deleteChange + "/undo", user.accessToken(), null))
                .hasStatusOk();
        assertThat(api.body(api.get("/api/v1/body-photos/" + id, user.accessToken()))
                        .get("deleted")
                        .asBoolean())
                .isFalse();

        // Erased for good: gone, and can't come back.
        JsonNode erased = api.body(api.delete("/api/v1/body-photos/" + id + "/erase", user.accessToken(), null));
        assertThat(erased.get("purged").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/body-photos/" + id + "/image", user.accessToken()))
                .hasStatus(410);
        assertThat(api.post("/api/v1/body-photos/" + id + "/restore", user.accessToken(), null))
                .hasStatus(409);
        assertThat(ownerJdbc().queryForMap("select image, figures from app.body_photo where id = ?::uuid", id))
                .containsEntry("image", null)
                .containsEntry("figures", null);
    }

    @Test
    void aLaterPhotoComparesWithTheOneBefore() throws Exception {
        TestUser user = agreedUser();
        String first = save(user, "FRONT", 0.085, LocalDate.now().minusDays(28));
        String second = save(user, "FRONT", 0.075, LocalDate.now());

        JsonNode later = api.body(api.get("/api/v1/body-photos/" + second, user.accessToken()));
        assertThat(later.get("comparedWith").asString()).isEqualTo(first);
        JsonNode waist = change(later, "waist");
        assertThat(waist.get("percent").asDouble()).isLessThan(-8);
        assertThat(waist.get("real").asBoolean()).isTrue();

        JsonNode comparison =
                api.body(api.get("/api/v1/body-photos/compare?a=" + second + "&b=" + first, user.accessToken()));
        assertThat(comparison.get("earlier").get("id").asString()).isEqualTo(first);
    }

    @Test
    void aFrontAndSidePairWithATapeMeasurementGivesCalibratedCentimetres() throws Exception {
        TestUser user = agreedUser();
        LocalDate day = LocalDate.now().minusDays(3);
        save(user, "FRONT", 0.085, day);
        String side = save(user, "SIDE", 0.085, day);
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        day.plusDays(1).toString(),
                                        "measurement",
                                        Map.of("typeKey", "waist", "value", 95.0))))))
                .hasStatus(201);

        JsonNode photo = api.body(api.get("/api/v1/body-photos/" + side, user.accessToken()));
        JsonNode waist = null;
        for (JsonNode c : photo.get("circumferences")) {
            if (c.get("site").asString().equals("waist")) {
                waist = c;
            }
        }
        assertThat(waist).isNotNull();
        assertThat(waist.get("calibrated").asBoolean()).isTrue();
        assertThat(waist.get("cm").asDouble()).isEqualTo(95.0);
    }

    @Test
    void withdrawingTheConsentErasesEveryPhoto() throws Exception {
        TestUser user = agreedUser();
        String id = save(user, "FRONT", 0.085, LocalDate.now());

        JsonNode consent = api.body(api.delete("/api/v1/body-photos/consent", user.accessToken(), null));

        assertThat(consent.get("current").asBoolean()).isFalse();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select purged_at is not null from app.body_photo where id = ?::uuid",
                                Boolean.class,
                                id))
                .isTrue();
        assertThat(process(user, "FRONT", 0.085)).hasStatus(403);
    }

    @Test
    void aProcessedPhotoIsHeldInTheDatabaseSoAnyInstanceCanSaveIt() throws Exception {
        TestUser user = agreedUser();
        String token = api.body(process(user, "FRONT", 0.085)).get("token").asString();

        // Held encrypted in the database, not in one server's memory.
        Map<String, Object> held = ownerJdbc()
                .queryForMap("select image, figures, expires_at from app.body_photo_pending where id = ?::uuid", token);
        assertThat(new String((byte[]) held.get("image"), java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("PNG");
        assertThat((String) held.get("figures")).matches("(?s)v[12]\\..*").doesNotContain("waist");

        MvcTestResult saved = api.post(
                "/api/v1/body-photos",
                user.accessToken(),
                Map.of("token", token, "occurredOn", LocalDate.now().toString()));
        assertThat(saved).hasStatus(201);
        String id = api.body(saved).get("photo").get("id").asString();
        assertThat(api.get("/api/v1/body-photos/" + id + "/image", user.accessToken()))
                .hasStatusOk();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.body_photo_pending where id = ?::uuid", Integer.class, token))
                .isZero();

        // Once saved, or after its 15 minutes, the token is spent.
        assertThat(api.post(
                        "/api/v1/body-photos",
                        user.accessToken(),
                        Map.of("token", token, "occurredOn", LocalDate.now().toString())))
                .hasStatus(410);
        String late = api.body(process(user, "FRONT", 0.085)).get("token").asString();
        ownerJdbc()
                .update(
                        "update app.body_photo_pending set expires_at = now() - interval '1 minute' where id = ?::uuid",
                        late);
        assertThat(api.post(
                        "/api/v1/body-photos",
                        user.accessToken(),
                        Map.of("token", late, "occurredOn", LocalDate.now().toString())))
                .hasStatus(410);

        // Another person can't save it.
        String mine = api.body(process(user, "FRONT", 0.085)).get("token").asString();
        TestUser other = agreedUser();
        assertThat(api.post(
                        "/api/v1/body-photos",
                        other.accessToken(),
                        Map.of("token", mine, "occurredOn", LocalDate.now().toString())))
                .hasStatus(410);
    }

    @Test
    void aPhotoWithNoBodyIsRefusedWithAReason() throws Exception {
        TestUser user = agreedUser();
        BufferedImage empty = new BufferedImage(900, 1600, BufferedImage.TYPE_INT_RGB);

        MvcTestResult result = upload(user, "FRONT", png(empty));

        assertThat(result).hasStatus(422);
        assertThat(api.body(result).get("reason").asString()).isEqualTo("NO_BODY");
    }

    @Test
    void anotherUserCantSeeAPhoto() throws Exception {
        TestUser owner = agreedUser();
        String id = save(owner, "FRONT", 0.085, LocalDate.now());
        TestUser other = agreedUser();

        assertThat(api.get("/api/v1/body-photos/" + id + "/image", other.accessToken()))
                .hasStatus(404);
        assertThat(api.get("/api/v1/body-photos/" + id, other.accessToken())).hasStatus(404);
    }

    @Test
    void photosAddedFromTheGalleryHaveTheirPoseFoundAndAreSavedAtOnce() throws Exception {
        TestUser user = agreedUser();
        LocalDate day = LocalDate.now().minusDays(20);

        MvcTestResult front = add(user, 1, day, "add-1");
        assertThat(front).hasStatus(201);
        JsonNode added = api.body(front);
        assertThat(added.get("photo").get("pose").asString()).isEqualTo("FRONT");
        assertThat(added.get("photo").get("occurredOn").asString()).isEqualTo(day.toString());
        assertThat(added.get("checked").asBoolean()).isTrue();

        MvcTestResult side = add(user, 0.15, day, "add-2");
        assertThat(side).hasStatus(201);
        assertThat(api.body(side).get("photo").get("pose").asString()).isEqualTo("SIDE");

        // A retry of the first one returns it, not a second copy.
        MvcTestResult again = add(user, 1, day, "add-1");
        assertThat(again).hasStatus(201);
        assertThat(api.body(again).get("photo").get("id").asString())
                .isEqualTo(added.get("photo").get("id").asString());
        JsonNode list = api.body(api.get("/api/v1/body-photos?from=" + day + "&to=" + day, user.accessToken()));
        assertThat(list.get("photos")).hasSize(2);

        // Removed afterwards like any photo.
        String id = added.get("photo").get("id").asString();
        assertThat(api.delete("/api/v1/body-photos/" + id, user.accessToken(), null))
                .hasStatusOk();
    }

    @Test
    void aHalfTurnedPhotoIsAddedWithLessConfidence() throws Exception {
        TestUser user = agreedUser();

        MvcTestResult added = add(user, 0.45, null, null);

        // Best effort (Simon, 1 Dec 2026): saved, with advice on why it's less certain.
        assertThat(added).hasStatus(201);
        JsonNode body = api.body(added);
        assertThat(body.get("photo").get("pose").asString()).isEqualTo("FRONT");
        assertThat(body.get("problems").findValuesAsString("code")).contains("POSE");
        // Dated today where the user is, which can be tomorrow in UTC.
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        JsonNode list = api.body(
                api.get("/api/v1/body-photos?from=" + today.minusDays(1) + "&to=" + today, user.accessToken()));
        assertThat(list.get("photos")).hasSize(1);
    }

    @Test
    void addingNeedsTheBodyPhotoConsent() throws Exception {
        TestUser user = Consents.consentedUser(api);

        assertThat(add(user, 1, null, null)).hasStatus(403);
    }

    private MvcTestResult add(TestUser user, double turn, LocalDate day, String key) throws Exception {
        claude.enqueue("bodyphoto/check_ok");
        FakeLandmarker.turn = turn;
        try {
            var request = mvc.post()
                    .uri("/api/v1/body-photos/add")
                    .header("Authorization", "Bearer " + user.accessToken())
                    .multipart()
                    .file(new MockMultipartFile(
                            "photo",
                            "photo.png",
                            "image/png",
                            png(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085))));
            if (day != null) {
                request = request.file(new MockMultipartFile(
                        "occurredOn", "", "text/plain", day.toString().getBytes()));
            }
            if (key != null) {
                request = request.header("Idempotency-Key", key);
            }
            return request.exchange();
        } finally {
            FakeLandmarker.turn = 1;
        }
    }

    private TestUser agreedUser() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put("/api/v1/body-photos/consent", user.accessToken(), Map.of("version", 1)))
                .hasStatusOk();
        return user;
    }

    private String save(TestUser user, String pose, double waistHalf, LocalDate day) throws Exception {
        MvcTestResult processed = process(user, pose, waistHalf);
        assertThat(processed).hasStatusOk();
        String token = api.body(processed).get("token").asString();
        MvcTestResult saved = api.post(
                "/api/v1/body-photos", user.accessToken(), Map.of("token", token, "occurredOn", day.toString()));
        assertThat(saved).hasStatus(201);
        return api.body(saved).get("photo").get("id").asString();
    }

    private MvcTestResult process(TestUser user, String pose, double waistHalf) throws Exception {
        claude.enqueue("bodyphoto/check_ok");
        FakeLandmarker.turn = pose.equals("SIDE") ? 0.15 : 1;
        try {
            return upload(user, pose, png(SyntheticBody.draw(1200, 1600, 600, 150, 1300, waistHalf)));
        } finally {
            FakeLandmarker.turn = 1;
        }
    }

    private MvcTestResult upload(TestUser user, String pose, byte[] photo) {
        return mvc.post()
                .uri("/api/v1/body-photos/process")
                .header("Authorization", "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("photo", "photo.png", "image/png", photo))
                .file(new MockMultipartFile("pose", "", "text/plain", pose.getBytes()))
                .exchange();
    }

    private static byte[] png(BufferedImage image) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static JsonNode level(JsonNode photo, String name) {
        for (JsonNode l : photo.get("levels")) {
            if (l.get("level").asString().equals(name)) {
                return l;
            }
        }
        throw new AssertionError("No " + name);
    }

    private static JsonNode change(JsonNode photo, String name) {
        for (JsonNode l : photo.get("changes")) {
            if (l.get("level").asString().equals(name)) {
                return l;
            }
        }
        throw new AssertionError("No change for " + name);
    }

    @Test
    void claudeChecksOnlyTheProcessedImageAndItsAdviceComesWithThePreview() throws Exception {
        TestUser user = agreedUser();
        claude.enqueue("bodyphoto/check_loose");

        MvcTestResult result = upload(user, "FRONT", png(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)));

        assertThat(result).hasStatusOk();
        JsonNode preview = api.body(result);
        assertThat(preview.get("checked").asBoolean()).isTrue();
        assertThat(preview.get("problems")).hasSize(1);
        assertThat(preview.get("problems").get(0).get("code").asString()).isEqualTo("LOOSE_CLOTHING");
        // What Claude saw is the processed image, at the processed size, not the 1200 × 1600 original.
        var request = claude.requests().getFirst();
        String sent = request.messages().getFirst().content().toString();
        assertThat(sent).contains("The pose stated is front.");
        String data = request.messages()
                .getFirst()
                .content()
                .contentBlockParams()
                .orElseThrow()
                .get(1)
                .asImage()
                .source()
                .asBase64()
                .data();
        BufferedImage seen = ImageIO.read(
                new ByteArrayInputStream(java.util.Base64.getDecoder().decode(data)));
        assertThat(seen.getWidth()).isEqualTo(BodyPhotoProcessor.OUT_WIDTH);
        assertThat(seen.getHeight()).isEqualTo(BodyPhotoProcessor.OUT_HEIGHT);
    }
}
