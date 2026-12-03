package app.relentless.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Subscribing to a calendar and what comes up (FR-SRC-08). A made-up calendar served on this machine,
 * so nothing here calls a real one.
 */
class CalendarFeedsIntegrationTest extends IntegrationTest {

    private static final String FEEDS = "/api/v1/calendar-feeds";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private HttpServer server;
    private volatile String calendar;
    private volatile int status = 200;

    @BeforeEach
    void serve() throws IOException {
        LocalDate soon = LocalDate.now().plusDays(2);
        calendar = String.join(
                "\r\n",
                "BEGIN:VCALENDAR",
                "BEGIN:VEVENT",
                "UID:test-1",
                "DTSTART;VALUE=DATE:" + DAY.format(soon),
                "SUMMARY:Maths test",
                "END:VEVENT",
                "BEGIN:VEVENT",
                "UID:weekly",
                "DTSTART;VALUE=DATE:" + DAY.format(soon),
                "RRULE:FREQ=WEEKLY",
                "SUMMARY:Timetabled class",
                "END:VEVENT",
                "END:VCALENDAR");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/calendar.ics", exchange -> {
            byte[] body = calendar.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/calendar");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String link() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/calendar.ics?key=made-up-secret";
    }

    private static Map<String, Object> add(String name, String link) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("link", link);
        return body;
    }

    @Test
    void aCalendarsDatesComeUpAndItsLinkIsNeverReturned() {
        TestUser user = Consents.consentedUser(api);
        JsonNode feeds = api.body(api.post(FEEDS, user.accessToken(), add("School", link())));
        JsonNode feed = feeds.get("feeds").get(0);
        assertThat(feed.get("host").stringValue()).isEqualTo("127.0.0.1");
        assertThat(feed.get("itemCount").intValue()).isEqualTo(1);
        assertThat(feeds.toString()).doesNotContain("made-up-secret");

        byte[] stored = ownerJdbc()
                .queryForObject("select url from app.calendar_feed where user_id = ?", byte[].class, user.id());
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("made-up-secret");

        JsonNode comingUp = api.body(api.get("/api/v1/coming-up", user.accessToken()));
        assertThat(comingUp.get("items")).hasSize(1);
        assertThat(comingUp.get("items").get(0).get("title").stringValue()).isEqualTo("Maths test");

        // A date coming up is never a session (FR-TRN-45).
        Integer sessions = ownerJdbc()
                .queryForObject("select count(*) from app.workout_session where user_id = ?", Integer.class, user.id());
        assertThat(sessions).isZero();

        String export = api.text(api.post("/api/v1/me/export", user.accessToken(), null));
        assertThat(export).contains("calendarFeeds").contains("Maths test").doesNotContain("made-up-secret");
    }

    @Test
    void readingAgainUpdatesAndDropsWhatsGone() {
        TestUser user = Consents.consentedUser(api);
        JsonNode feed = api.body(api.post(FEEDS, user.accessToken(), add("School", link())))
                .get("feeds")
                .get(0);
        String id = feed.get("id").stringValue();
        calendar = calendar.replace("SUMMARY:Maths test", "SUMMARY:Maths test moved");
        api.body(api.post(FEEDS + "/" + id + "/read", user.accessToken(), null));
        List<JsonNode> items = api.body(api.get("/api/v1/coming-up", user.accessToken()))
                .get("items")
                .valueStream()
                .toList();
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("title").stringValue()).isEqualTo("Maths test moved");

        // A failing read keeps what's there and says why.
        status = 404;
        JsonNode failing = api.body(api.post(FEEDS + "/" + id + "/read", user.accessToken(), null))
                .get("feeds")
                .get(0);
        assertThat(failing.get("status").stringValue()).isEqualTo("FAILING");
        assertThat(failing.get("lastError").stringValue()).isEqualTo("NOT_FOUND");
        assertThat(api.body(api.get("/api/v1/coming-up", user.accessToken())).get("items"))
                .hasSize(1);

        // Hidden, it no longer comes up; removed, its items go too.
        String itemId = items.get(0).get("id").stringValue();
        assertThat(api.put("/api/v1/coming-up/" + itemId + "/hidden", user.accessToken(), Map.of("hidden", true)))
                .hasStatus(204);
        assertThat(api.body(api.get("/api/v1/coming-up", user.accessToken())).get("items"))
                .isEmpty();
        api.delete(FEEDS + "/" + id, user.accessToken(), null);
        Integer left = ownerJdbc()
                .queryForObject("select count(*) from app.coming_up_item where user_id = ?", Integer.class, user.id());
        assertThat(left).isZero();
    }

    @Test
    void aLinkThatIsntACalendarIsNotSaved() {
        TestUser user = Consents.consentedUser(api);
        calendar = "<html>Sign in</html>";
        assertThat(api.post(FEEDS, user.accessToken(), add("School", link()))).hasStatus(422);
        assertThat(api.post(FEEDS, user.accessToken(), add("School", "ftp://example.test/cal.ics")))
                .hasStatus(422);
        assertThat(api.body(api.get(FEEDS, user.accessToken())).get("feeds")).isEmpty();
    }

    @Test
    void aPrivateAddressIsRefused() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.post(FEEDS, user.accessToken(), add("School", "https://169.254.169.254/latest/cal.ics")))
                .hasStatus(422);
        assertThat(api.post(FEEDS, user.accessToken(), add("School", "webcal://10.0.0.1/cal.ics")))
                .hasStatus(422);
    }
}
