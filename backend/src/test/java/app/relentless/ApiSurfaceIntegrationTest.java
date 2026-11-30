package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** The public parts of the API: the health check and the OpenAPI document. */
class ApiSurfaceIntegrationTest extends IntegrationTest {

    @Test
    void theHealthCheckIsPublicAndRevealsNoDetails() {
        MvcTestResult result = api.get("/actuator/health", null);

        assertThat(result).hasStatusOk();
        JsonNode health = api.body(result);
        assertThat(health.get("status").stringValue()).isEqualTo("UP");
        assertThat(health.has("components")).isFalse();
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() {
        assertThat(api.get("/actuator/env", null).getResponse().getStatus()).isIn(401, 404);
        assertThat(api.get("/actuator/metrics", null).getResponse().getStatus()).isIn(401, 404);
    }

    @Test
    void theOpenApiDocumentDescribesTheEndpoints() {
        MvcTestResult result = api.get("/v3/api-docs", null);

        assertThat(result).hasStatusOk();
        JsonNode paths = api.body(result).get("paths");
        assertThat(paths.propertyNames())
                .contains(
                        "/api/v1/auth/google",
                        "/api/v1/auth/google/link",
                        "/api/v1/auth/login",
                        "/api/v1/auth/refresh",
                        "/api/v1/auth/logout",
                        "/api/v1/me",
                        "/api/v1/me/consents",
                        "/api/v1/me/export",
                        "/api/v1/settings");
        assertThat(api.body(result).get("components").get("schemas").propertyNames())
                .as("every request and response type has its own schema")
                .contains("ConsentsResponse", "SettingsResponse", "SettingValue", "ProfileResponse", "TokenResponse");
        assertThat(api.text(result)).doesNotContain("CurrentUser");
    }

    @Test
    void everyOperationHasItsOwnName() {
        JsonNode paths = api.body(api.get("/v3/api-docs", null)).get("paths");
        List<String> operationIds = new ArrayList<>();
        paths.forEach(path -> path.forEach(
                operation -> operationIds.add(operation.get("operationId").stringValue())));

        // When two handler methods share a name, springdoc numbers them (get, get_1, get_2) in the
        // order it finds them. The names would then change at random in openapi.json and in the
        // Flutter client generated from it.
        assertThat(operationIds)
                .as("clashing method names need an explicit @Operation(operationId = ...)")
                .doesNotHaveDuplicates()
                .noneMatch(id -> id.matches(".*_\\d+"));
    }

    @Test
    void responsesAskForHsts() {
        MvcTestResult result =
                mvc.get().uri("https://api.example.com/actuator/health").exchange();

        assertThat(result.getResponse().getHeader("Strict-Transport-Security")).contains("max-age=31536000");
    }
}
