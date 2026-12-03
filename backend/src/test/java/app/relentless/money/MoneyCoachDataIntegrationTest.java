package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * What the coach may see of someone's money (FR-MON-14, FR-MON-15, FR-MON-17): figures by code,
 * cleaned descriptions only, nothing while it isn't shared, and no bank feed record. Made-up figures.
 */
class MoneyCoachDataIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Autowired
    private MoneyCoachData coach;

    @Test
    void theCoachSeesFiguresAndCleanedRecordsOnlyWhileShared() {
        TestUser user = Consents.consentedUser(api);
        assertThat(coach.figures(user.id(), null)).containsEntry("available", false);

        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true));
        UUID wallet = UUID.fromString(
                api.body(api.post(MONEY + "/accounts", user.accessToken(), Map.of("name", "Wallet", "kind", "cash")))
                        .get("id")
                        .stringValue());
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        api.post(
                MONEY + "/transactions",
                user.accessToken(),
                Map.of(
                        "accountId",
                        wallet,
                        "occurredOn",
                        today.toString(),
                        "amountCents",
                        -1_250,
                        "description",
                        "Paid 4000 1234 5678 9010 at a stall"));

        Map<String, Object> figures = coach.figures(user.id(), "last:7");
        assertThat(figures).containsEntry("available", true).containsEntry("spent", new BigDecimal("12.50"));
        assertThat(figures.get("judgedTo")).isEqualTo(today);

        Map<String, Object> records = coach.records(user.id(), "last:7", null, "stall");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) records.get("records");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst()).containsEntry("amount", new BigDecimal("-12.50"));
        assertThat((String) rows.getFirst().get("description")).doesNotContain("1234");

        assertThatThrownBy(() -> coach.figures(user.id(), "yesterday")).isInstanceOf(IllegalArgumentException.class);

        // Turned off: nothing, though Money stays on.
        api.put(MONEY + "/settings", user.accessToken(), Map.of("coachCanSee", false));
        assertThat(coach.records(user.id(), null, null, null)).containsEntry("available", false);
    }

    @Test
    void recordsFromABankFeedStayWithCode() {
        TestUser user = Consents.consentedUser(api);
        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true));
        JsonNode started = api.body(api.post(MONEY + "/feeds/connect", user.accessToken(), null));
        var query = UriComponentsBuilder.fromUri(URI.create(started.get("url").stringValue()))
                .build()
                .getQueryParams();
        Map<String, String> back = new HashMap<>();
        back.put("state", URLDecoder.decode(query.getFirst("state"), StandardCharsets.UTF_8));
        back.put("code", query.getFirst("code"));
        api.post(MONEY + "/feeds/complete", user.accessToken(), back);

        Map<String, Object> records = coach.records(user.id(), "last:60", null, null);
        assertThat((List<?>) records.get("records")).isEmpty();
        assertThat((Integer) records.get("fromBankFeedsLeftOut")).isGreaterThan(0);
        // The figures still count them.
        assertThat((BigDecimal) coach.figures(user.id(), "last:60").get("moneyIn"))
                .isPositive();
    }
}
