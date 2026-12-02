package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A brand-new account works everywhere before it has any data (SPEC R2, §4.1). Every read in the
 * API is called for someone who has only just signed up: with nothing consented, and with every
 * consent given but no profile, no goals and nothing logged. None may fail with a server error.
 *
 * <p>The reads come from {@code openapi.json}, so a new endpoint is covered without being listed
 * here. Reads that need a query parameter get a value for the parameters named below; one that
 * needs any other parameter, or a path id, is left to its own tests.
 */
class NewUserReadinessIntegrationTest extends IntegrationTest {

    private static final Path SPEC = Path.of("openapi.json");

    /** Values for the required query parameters that need nothing from the account. */
    private static final Map<String, String> QUERY_VALUES = Map.of(
            "from", LocalDate.now().minusDays(7).toString(),
            "to", LocalDate.now().toString(),
            "date", LocalDate.now().toString());

    /** Reads that call Claude or reach outside the API, which other tests cover with their fakes. */
    private static final Set<String> SKIPPED = Set.of("/api/v1/health");

    @Test
    void aNewAccountWithNoConsentsGetsNoServerErrors() throws IOException {
        TestUser user = api.registerUser();
        assertNoServerErrors(user);
    }

    @Test
    void aNewAccountWithEveryConsentButNoDataGetsNoServerErrors() throws IOException {
        TestUser user = Consents.consentedUser(api);
        assertNoServerErrors(user);
    }

    private void assertNoServerErrors(TestUser user) throws IOException {
        List<String> reads = reads();
        assertThat(reads).as("reads found in openapi.json").hasSizeGreaterThan(30);
        Map<String, Integer> failures = new LinkedHashMap<>();
        for (String path : reads) {
            int status = api.get(path, user.accessToken()).getResponse().getStatus();
            if (status >= 500) {
                failures.put(path, status);
            }
        }
        assertThat(failures).as("reads that failed for a new account").isEmpty();
    }

    /** Every GET with no path variable whose required query parameters have a value above. */
    private List<String> reads() throws IOException {
        JsonNode paths = json.readTree(Files.readString(SPEC)).get("paths");
        List<String> out = new ArrayList<>();
        for (var entry : paths.properties()) {
            String path = entry.getKey();
            JsonNode get = entry.getValue().get("get");
            if (get == null || path.contains("{") || SKIPPED.contains(path)) {
                continue;
            }
            StringBuilder query = new StringBuilder();
            boolean covered = true;
            JsonNode parameters = get.get("parameters");
            if (parameters != null) {
                for (JsonNode parameter : parameters) {
                    if (!parameter.path("required").asBoolean(false)) {
                        continue;
                    }
                    String value = QUERY_VALUES.get(parameter.get("name").asString());
                    if (value == null || !"query".equals(parameter.path("in").asString())) {
                        covered = false;
                        break;
                    }
                    query.append(query.isEmpty() ? '?' : '&')
                            .append(parameter.get("name").asString())
                            .append('=')
                            .append(value);
                }
            }
            if (covered) {
                out.add(path + query);
            }
        }
        return out;
    }
}
