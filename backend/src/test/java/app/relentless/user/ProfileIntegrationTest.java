package app.relentless.user;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** GET and PATCH /api/v1/me (FR-ACC-04). */
class ProfileIntegrationTest extends IntegrationTest {

    @Test
    void aNewProfileStartsWithTheConfiguredDefaults() {
        TestUser user = api.registerUser();

        JsonNode profile = api.body(api.get("/api/v1/me", user.accessToken()));

        assertThat(profile.get("email").stringValue()).isEqualTo(user.email());
        assertThat(profile.get("timezone").stringValue()).isEqualTo(TestApi.TIMEZONE);
        assertThat(profile.get("units").stringValue()).isEqualTo("METRIC");
        assertThat(profile.get("weekStart").stringValue()).isEqualTo("MONDAY");
        assertThat(profile.get("dob").isNull()).isTrue();
    }

    @Test
    void patchChangesOnlyTheFieldsSent() {
        TestUser user = api.registerUser();
        api.patch("/api/v1/me", user.accessToken(), Map.of("preferredName", "Sam", "heightCm", 178.5));

        MvcTestResult result = api.patch(
                "/api/v1/me",
                user.accessToken(),
                Map.of("dob", "1980-02-29", "sex", "MALE", "weekStart", "SUNDAY", "timezone", "Australia/Perth"));

        assertThat(result).hasStatusOk();
        JsonNode profile = api.body(api.get("/api/v1/me", user.accessToken()));
        assertThat(profile.get("preferredName").stringValue()).isEqualTo("Sam");
        assertThat(profile.get("heightCm").decimalValue()).isEqualByComparingTo("178.5");
        assertThat(profile.get("dob").stringValue()).isEqualTo("1980-02-29");
        assertThat(profile.get("sex").stringValue()).isEqualTo("MALE");
        assertThat(profile.get("weekStart").stringValue()).isEqualTo("SUNDAY");
        assertThat(profile.get("timezone").stringValue()).isEqualTo("Australia/Perth");

        // Date of birth, sex and height are encrypted with the person's key (SPEC FR-KEY-01).
        for (Object stored : ownerJdbc()
                .queryForMap("select dob, sex, height_cm from app.app_user where id = ?", user.id())
                .values()) {
            assertThat(((byte[]) stored)[0]).as("encrypted").isIn((byte) 1, (byte) 2);
            assertThat(new String((byte[]) stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                    .doesNotContain("1980", "MALE", "178");
        }
    }

    @Test
    void invalidValuesAreRefused() {
        TestUser user = api.registerUser();

        assertThat(api.patch("/api/v1/me", user.accessToken(), Map.of("timezone", "Mars/Olympus_Mons")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch("/api/v1/me", user.accessToken(), Map.of("heightCm", 300)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch(
                        "/api/v1/me",
                        user.accessToken(),
                        Map.of("dob", LocalDate.now().plusDays(1).toString())))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch("/api/v1/me", user.accessToken(), Map.of("units", "CUBITS")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }
}
