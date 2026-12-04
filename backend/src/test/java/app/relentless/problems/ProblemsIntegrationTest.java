package app.relentless.problems;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Problems the apps report and Something's off notes, kept without health data and shown in the
 * admin console (SPEC FR-ADM-15, FR-ADM-16), and the first-run funnel (FR-ADM-17).
 */
class ProblemsIntegrationTest extends IntegrationTest {

    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private TestUser admin;
    private TestUser member;

    @BeforeEach
    void anAdminAndAMember() {
        admin = api.registerUser();
        member = api.registerUser();
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
    }

    @AfterEach
    void revoke() {
        ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, admin.email());
    }

    @Test
    void theSameProblemTwiceIsOneRowWithACountAndNoHealthData() {
        Map<String, Object> failed = problem("log_failed");
        failed.put("screen", "/log/day/2026-12-03");
        failed.put("method", "POST");
        failed.put("route", "/api/v1/conversations/7c9e6679-7425-40de-944b-e07fc1f90ae7/messages");
        failed.put("status", 502);
        failed.put("message", "DioException: \"2 eggs and 82.5 g oats\" got no reply");
        failed.put("count", 2);

        for (int i = 0; i < 2; i++) {
            assertThat(api.post("/api/v1/me/problems", member.accessToken(), batch(failed)))
                    .hasStatus(HttpStatus.NO_CONTENT);
        }

        List<Map<String, Object>> rows = ownerJdbc()
                .queryForList(
                        "select kind, screen, detail, count from app.problem_report where user_id = ?", member.id());
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().get("count")).isEqualTo(4);
        assertThat(rows.getFirst().get("screen")).isEqualTo("/log/day/{date}");
        String detail = (String) rows.getFirst().get("detail");
        assertThat(detail).startsWith("POST /api/v1/conversations/{id}/messages · 502");
        assertThat(detail).doesNotContain("eggs").doesNotContain("82");
    }

    @Test
    void anUnknownKindIsRefused() {
        assertThat(api.post("/api/v1/me/problems", member.accessToken(), batch(problem("server"))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theAdminSeesANoteWithTheProblemsBeforeItAndNothingThatSaysWho() {
        Map<String, Object> crash = problem("crash");
        crash.put("screen", "/today");
        crash.put("message", "Null check operator used on a null value");
        api.post("/api/v1/me/problems", member.accessToken(), batch(crash));
        assertThat(api.post(
                        "/api/v1/me/something-off",
                        member.accessToken(),
                        Map.of(
                                "screen",
                                "/today",
                                "words",
                                "Today went blank after I logged lunch",
                                "build",
                                "0.1.0+1")))
                .hasStatus(HttpStatus.NO_CONTENT);

        byte[] sealed = ownerJdbc()
                .queryForObject("select words from app.feedback_note where user_id = ?", byte[].class, member.id());
        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("blank");

        JsonNode body = api.body(api.get("/api/v1/admin/problems", admin.accessToken()));
        JsonNode note = body.get("notes").get(0);
        assertThat(note.get("label").stringValue()).startsWith("Member ");
        assertThat(note.get("words").stringValue()).isEqualTo("Today went blank after I logged lunch");
        assertThat(note.get("problems")).hasSize(1);
        assertThat(note.get("problems").get(0).get("kind").stringValue()).isEqualTo("crash");
        assertThat(body.get("problems").get(0).get("detail").stringValue())
                .isEqualTo("Null check operator used on a null value");

        String text = body.toString();
        assertThat(UUID_TEXT.matcher(text).find()).as("no ids").isFalse();
        assertThat(text).doesNotContain(member.email());

        assertThat(api.get("/api/v1/admin/problems", member.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aScreenshotIsCleanedSealedAndShownOnlyToTheAdmin() throws IOException {
        MvcTestResult sent = mvc.post()
                .uri("/api/v1/me/something-off/with-screenshot")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + member.accessToken())
                .multipart()
                .file(new MockMultipartFile("screenshot", "screen.png", "image/png", png(400, 860)))
                .file(new MockMultipartFile("screen", "", "text/plain", "/today".getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile(
                        "words", "", "text/plain", "The ring is blank".getBytes(StandardCharsets.UTF_8)))
                .exchange();
        assertThat(sent).hasStatus(HttpStatus.NO_CONTENT);

        Map<String, Object> row = ownerJdbc()
                .queryForMap("select screenshot, screenshot_ref from app.feedback_note where user_id = ?", member.id());
        byte[] sealed = (byte[]) row.get("screenshot");
        assertThat(sealed).isNotNull();
        assertThat(ImageIO.read(new ByteArrayInputStream(sealed)))
                .as("sealed, not a picture")
                .isNull();

        JsonNode note = api.body(api.get("/api/v1/admin/problems", admin.accessToken()))
                .get("notes")
                .get(0);
        assertThat(note.get("words").stringValue()).isEqualTo("The ring is blank");
        String ref = note.get("screenshotRef").stringValue();
        assertThat(ref)
                .isEqualTo(row.get("screenshot_ref"))
                .doesNotContain(member.id().toString());

        MvcTestResult image = api.get("/api/v1/admin/problems/screenshots/" + ref, admin.accessToken());
        assertThat(image).hasStatusOk().hasContentType("image/jpeg");
        assertThat(image).headers().hasValue(HttpHeaders.CACHE_CONTROL, "no-store");
        BufferedImage jpeg = ImageIO.read(
                new ByteArrayInputStream(image.getMvcResult().getResponse().getContentAsByteArray()));
        assertThat(jpeg.getHeight()).isEqualTo(860);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.audit_event where user_id = ? and resource_id = 'problems-screenshot'",
                                Integer.class,
                                admin.id()))
                .isEqualTo(1);

        assertThat(api.get("/api/v1/admin/problems/screenshots/" + ref, member.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/admin/problems/screenshots/nothing-by-this-ref-at-al", admin.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);

        // Past 30 days the console no longer shows it, even before the sweep erases it.
        ownerJdbc()
                .update("update app.feedback_note set at = now() - interval '31 days' where user_id = ?", member.id());
        assertThat(api.get("/api/v1/admin/problems/screenshots/" + ref, admin.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void somethingThatIsntAPictureIsRefused() {
        MvcTestResult sent = mvc.post()
                .uri("/api/v1/me/something-off/with-screenshot")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + member.accessToken())
                .multipart()
                .file(new MockMultipartFile(
                        "screenshot", "screen.png", "image/png", "not a picture".getBytes(StandardCharsets.UTF_8)))
                .exchange();
        assertThat(sent).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.feedback_note where user_id = ?", Integer.class, member.id()))
                .isZero();
    }

    @Test
    void firstRunCountsWhatANewPersonHasDone() {
        api.get("/api/v1/me", member.accessToken());

        JsonNode body = api.body(api.get("/api/v1/admin/first-run", admin.accessToken()));
        assertThat(body.get("people").asInt()).isGreaterThanOrEqualTo(2);
        JsonNode steps = body.get("steps");
        assertThat(steps).hasSize(6);
        assertThat(steps.get(0).get("key").stringValue()).isEqualTo("consent");
        JsonNode row = null;
        for (JsonNode r : body.get("rows")) {
            if (!r.get("key").stringValue().equals("you")
                    && !r.get("beforeRecording").asBoolean()) {
                row = r;
            }
        }
        assertThat(row).isNotNull();
        assertThat(row.get("goalSeenMinutes").isNull()).isTrue();

        assertThat(ownerJdbc()
                        .queryForList("select step from app.first_use where user_id = ?", String.class, member.id()))
                .contains("settings");
    }

    @Test
    void theOverviewCarriesTheHeadline() {
        JsonNode retention =
                api.body(api.get("/api/v1/admin/overview", admin.accessToken())).get("retention");
        assertThat(retention.has("goalCheck3Week4")).isTrue();
    }

    private static byte[] png(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(java.awt.Color.DARK_GRAY);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static Map<String, Object> problem(String kind) {
        Map<String, Object> problem = new HashMap<>();
        problem.put("kind", kind);
        return problem;
    }

    private static Map<String, Object> batch(Map<String, Object> problem) {
        return Map.of("build", "0.1.0+29411234 a1b2c3d", "problems", List.of(problem));
    }
}
