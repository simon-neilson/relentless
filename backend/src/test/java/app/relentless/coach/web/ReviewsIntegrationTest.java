package app.relentless.coach.web;

import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.CoachTesting.Event;
import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Weekly and session reviews, against recorded Claude responses (FR-COACH-03, FR-COACH-04). */
class ReviewsIntegrationTest extends IntegrationTest {

    private static final String SESSION = "5f0c2a8e-1b7d-4c55-9b0e-0d6f1e6a2c11";

    @Autowired
    private RecordedClaudeGateway claude;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = consentedUser(api);
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void theWeeklyReviewCoversTheLastFullWeekAndAlwaysEmbedsTheBodyAndEnergyChart() {
        // The week starts on Wednesday for this user (FR-COACH-04: the week start is a setting).
        api.patch("/api/v1/me", user.accessToken(), Map.of("weekStart", "WEDNESDAY"));
        claude.play("weekly-review");

        JsonNode review = last(events(api, json, api.post("/api/v1/reviews/weekly", user.accessToken(), null)))
                .data();

        LocalDate start = LocalDate.parse(review.get("periodStart").stringValue());
        LocalDate end = LocalDate.parse(review.get("periodEnd").stringValue());
        assertThat(start.getDayOfWeek()).hasToString("WEDNESDAY");
        assertThat(end).isEqualTo(start.plusDays(6));
        assertThat(end).isBefore(LocalDate.now(java.time.ZoneId.of("Australia/Sydney")));
        // The coach left the chart out, so it was added after the first paragraph, over 4 weeks.
        String chart = "{{chart:body-energy from=" + end.minusDays(27) + " to=" + end + "}}";
        assertThat(review.get("bodyMd").stringValue())
                .contains("follow the scale.\n\n" + chart + "\n\n## Body and energy");
        assertThat(review.get("charts")).singleElement().satisfies(c -> {
            assertThat(c.get("kind").stringValue()).isEqualTo("body-energy");
            assertThat(c.get("from").stringValue()).isEqualTo(end.minusDays(27).toString());
        });
        assertThat(review.get("stats").findValuesAsString("id")).containsExactly("s1", "s2", "s3", "s4", "s5");
        assertThat(review.get("uncitedFigures")).isEmpty();
        JsonNode request = json.readTree(ObjectMappers.jsonMapper()
                .valueToTree(claude.requests().getFirst()._body())
                .toString());
        assertThat(request.get("output_config").get("effort").stringValue()).isEqualTo("high");
        assertThat(request.get("messages").get(1).get("content").stringValue())
                .contains("week starts on Wednesday")
                .contains("This covers Wednesday");
    }

    @Test
    void aWeeksReviewIsWrittenOnce() {
        claude.play("weekly-review");
        api.post("/api/v1/reviews/weekly", user.accessToken(), null);

        List<Event> again = events(api, json, api.post("/api/v1/reviews/weekly", user.accessToken(), null));

        assertThat(again).extracting(Event::name).containsExactly("done");
    }

    @Test
    void aWeekThatHasntStartedCantBeReviewed() {
        assertThat(api.post(
                        "/api/v1/reviews/weekly?weekStart=" + LocalDate.now().plusDays(10), user.accessToken(), null))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theSessionReviewIsAboutTheSessionJustFinished() {
        claude.play("session-review");

        JsonNode review = last(events(
                        api, json, api.post("/api/v1/reviews/sessions/" + SESSION, user.accessToken(), null)))
                .data();

        assertThat(review.get("task").stringValue()).isEqualTo("session_review");
        assertThat(review.get("subjectId").stringValue()).isEqualTo(SESSION);
        assertThat(review.get("bodyMd").stringValue()).contains("5,486 kg {{stat:s1}}");
        assertThat(review.get("stats").get(0).get("tool").stringValue()).isEqualTo("get_session");
        JsonNode request = json.readTree(ObjectMappers.jsonMapper()
                .valueToTree(claude.requests().getFirst()._body())
                .toString());
        assertThat(request.get("output_config").get("effort").stringValue()).isEqualTo("medium");
        assertThat(request.get("messages").get(0).get("content").stringValue()).contains(SESSION);

        // Asked again, the same session's review comes back without calling Claude.
        assertThat(events(api, json, api.post("/api/v1/reviews/sessions/" + SESSION, user.accessToken(), null)))
                .extracting(Event::name)
                .containsExactly("done");
    }

    @Test
    void reviewsAreListedNewestFirstAndCanBeFiltered() {
        claude.play("weekly-review");
        api.post("/api/v1/reviews/weekly", user.accessToken(), null);
        claude.play("session-review");
        api.post("/api/v1/reviews/sessions/" + SESSION, user.accessToken(), null);

        JsonNode all = api.body(api.get("/api/v1/reviews", user.accessToken())).get("outputs");
        assertThat(all).hasSize(2);
        assertThat(all.findValuesAsString("task")).containsExactlyInAnyOrder("weekly_review", "session_review");
        JsonNode weekly = api.body(api.get("/api/v1/reviews?task=weekly_review", user.accessToken()))
                .get("outputs");
        assertThat(weekly)
                .singleElement()
                .satisfies(r -> assertThat(r.get("title").stringValue()).isEqualTo("The week in one line"));
        assertThat(api.get("/api/v1/reviews?task=briefing", user.accessToken())).hasStatus(HttpStatus.BAD_REQUEST);

        // A session's summary finds its own review, and no other session's.
        assertThat(api.body(api.get("/api/v1/reviews?sessionId=" + SESSION, user.accessToken()))
                        .get("outputs"))
                .singleElement()
                .satisfies(r -> assertThat(r.get("subjectId").stringValue()).isEqualTo(SESSION));
        assertThat(api.body(api.get("/api/v1/reviews?sessionId=" + UUID.randomUUID(), user.accessToken()))
                        .get("outputs"))
                .isEmpty();
        assertThat(api.get("/api/v1/reviews/" + weekly.get(0).get("id").stringValue(), user.accessToken()))
                .hasStatusOk();
    }
}
