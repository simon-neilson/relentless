package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Estimates from measurements end to end, with made-up figures (FR-MEAS-06 to FR-MEAS-08). */
class EstimatesIntegrationTest extends IntegrationTest {

    private static final LocalDate EARLIER = LocalDate.now(ZoneOffset.UTC).minusDays(60);
    private static final LocalDate LATER = LocalDate.now(ZoneOffset.UTC).minusDays(3);

    private TestUser user;

    @BeforeEach
    void setUp() {
        user = Consents.consentedUser(api);
        api.patch(
                "/api/v1/me",
                user.accessToken(),
                Map.of(
                        "dob",
                        LocalDate.now(ZoneOffset.UTC).minusYears(40).minusDays(100),
                        "sex",
                        "MALE",
                        "heightCm",
                        185));
    }

    @Test
    void twoWaistsAndTwoThighsAreDistinctTypesThatSayWhatTheyreFor() {
        JsonNode types = api.body(api.get("/api/v1/measurement-types", user.accessToken()))
                .get("types");

        Map<String, String> labels = new java.util.HashMap<>();
        Map<String, String> purposes = new java.util.HashMap<>();
        for (JsonNode type : types) {
            labels.put(type.get("key").stringValue(), type.get("label").stringValue());
            JsonNode purpose = type.get("purpose");
            purposes.put(
                    type.get("key").stringValue(), purpose == null || purpose.isNull() ? null : purpose.stringValue());
        }
        assertThat(labels)
                .containsEntry("waist", "Waist at navel")
                .containsEntry("waist_midpoint", "Waist at midpoint")
                .containsEntry("thigh", "Mid-thigh")
                .containsEntry("upper_thigh", "Upper thigh");
        assertThat(purposes.get("waist_midpoint")).contains("visceral fat");
        assertThat(purposes.get("waist")).isNotBlank();
    }

    @Test
    void nothingYetSaysWhatsNeeded() {
        JsonNode list = api.body(api.get("/api/v1/trends/estimates", user.accessToken()));

        JsonNode visceral = find(list.get("estimates"), "visceralFat");
        assertThat(visceral.get("latest").isNull()).isTrue();
        assertThat(visceral.get("needs").get("measurements").findValuesAsString("key"))
                .containsExactly("waist_midpoint", "upper_thigh");
        assertThat(visceral.get("needs").get("profile").size()).isZero();
    }

    @Test
    void anEstimateWithItsRangeChangeAndWorking() {
        log(EARLIER, "waist_midpoint", 104);
        log(EARLIER, "upper_thigh", 62);
        log(LATER, "waist_midpoint", 99);
        log(LATER, "upper_thigh", 63.2);
        log(LATER.minusDays(1), "waist", 101); // at the navel: never used for the estimate

        JsonNode estimate = api.body(api.get("/api/v1/trends/estimates/visceralFat?window=all", user.accessToken()));

        assertThat(estimate.get("points").size()).isEqualTo(2);
        JsonNode latest = estimate.get("latest");
        assertThat(latest.get("value").doubleValue())
                .isCloseTo(6 * 99 - 4.41 * 63.2 + 1.19 * 40 - 213.65, within(0.01));
        assertThat(latest.get("high").doubleValue() - latest.get("value").doubleValue())
                .isCloseTo(113, within(0.01));
        assertThat(estimate.get("change").get("drivers").findValuesAsString("input"))
                .containsExactly("waist_midpoint", "upper_thigh", "age");
        assertThat(estimate.get("companion").get("latest").get("value").doubleValue())
                .isCloseTo(99 / 185.0, within(0.001));
        assertThat(estimate.get("equation").get("source").stringValue()).contains("Samouda");

        JsonNode working = api.body(api.get("/api/v1/stats/explain?figure=estimate.visceralFat", user.accessToken()));
        assertThat(working.get("label").stringValue()).isEqualTo("Visceral fat (estimated)");
        assertThat(working.get("worked").stringValue()).startsWith("6 × 99.0");
        assertThat(working.get("notes").toString()).contains("Likely between").contains("not a scan");

        JsonNode stat = api.body(
                api.get("/api/v1/stats?metric=estimate.visceralFat&window=all&aggregation=last", user.accessToken()));
        assertThat(stat.get("value").doubleValue())
                .isCloseTo(latest.get("value").doubleValue(), within(0.01));
        assertThat(stat.get("provenanceMix").get("estimated").doubleValue()).isEqualTo(1.0);

        // Never saved as a measurement (FR-MEAS-03).
        JsonNode scans = api.body(api.get(
                "/api/v1/stats?metric=measurement.visceral_fat_area&window=all&aggregation=last", user.accessToken()));
        assertThat(scans.get("value").isNull()).isTrue();
    }

    private void log(LocalDate day, String key, double value) {
        api.post(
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
                                Map.of("typeKey", key, "value", value)))));
    }

    private static JsonNode find(JsonNode estimates, String key) {
        for (JsonNode estimate : estimates) {
            if (estimate.get("equation").get("key").stringValue().equals(key)) {
                return estimate;
            }
        }
        throw new AssertionError("No estimate " + key);
    }
}
