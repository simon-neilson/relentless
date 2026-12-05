package app.relentless.problems;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.problems.InvestigationPoke.Claim;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Investigations start themselves (SPEC FR-ADM-19, D70): the investigator reads the Problems page
 * with its own key and nothing else, and the server's pokes are claimed at most once per gap,
 * without losing what comes in between.
 */
class InvestigatorIntegrationTest extends IntegrationTest {

    /** As application-test.yml. */
    private static final String KEY = "not-a-secret-not-a-secret-not-a-secret";

    private static final String HEADER = "X-Relentless-Investigator";

    private TestUser admin;
    private TestUser member;

    @BeforeEach
    void anAdminAndAMember() {
        admin = api.registerUser();
        member = api.registerUser();
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
        ownerJdbc()
                .update("update app.investigation_poke set last_at = null, window_from = null,"
                        + " note_pending = false, problem_pending = false, last_ok_at = null,"
                        + " last_status = null, last_error = null");
    }

    @AfterEach
    void revoke() {
        ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, admin.email());
    }

    @Test
    void theInvestigatorReadsANoteWithItsWordsWithItsKey() {
        assertThat(api.post(
                        "/api/v1/me/something-off",
                        member.accessToken(),
                        Map.of("screen", "/today", "words", "The ring stayed empty", "build", "0.1.0+1")))
                .hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult read = investigator("/api/v1/investigator/problems", KEY);
        assertThat(read).hasStatusOk();
        JsonNode body = api.body(read);
        assertThat(body.get("notes").toString()).contains("The ring stayed empty");
        assertThat(body.toString()).doesNotContain(member.email());

        Integer audited = ownerJdbc()
                .queryForObject(
                        "select count(*) from app.audit_event where resource_id = 'problems-investigator'",
                        Integer.class);
        assertThat(audited).isPositive();
    }

    @Test
    void onlyAnAdminsOrAPermittedPersonsReportsAreActionable() {
        api.post("/api/v1/me/something-off", member.accessToken(), Map.of("screen", "/today", "words", "Member's"));
        api.post("/api/v1/me/something-off", admin.accessToken(), Map.of("screen", "/today", "words", "Admin's"));

        assertThat(actionable("Member's")).isFalse();
        assertThat(actionable("Admin's")).isTrue();

        ownerJdbc().queryForObject("select app.grant_feedback_actioner(?)", String.class, member.email());
        try {
            assertThat(actionable("Member's")).isTrue();
        } finally {
            ownerJdbc().queryForObject("select app.revoke_feedback_actioner(?)", String.class, member.email());
        }
        assertThat(actionable("Member's")).isFalse();
    }

    private boolean actionable(String words) {
        for (JsonNode note :
                api.body(investigator("/api/v1/investigator/problems", KEY)).get("notes")) {
            if (note.get("words").stringValue().equals(words)) {
                return note.get("actionable").booleanValue();
            }
        }
        throw new AssertionError("No note with those words");
    }

    @Test
    void withoutTheKeyTheRoutesArentThere() {
        assertThat(investigator("/api/v1/investigator/problems", null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(investigator("/api/v1/investigator/problems", KEY + "x")).hasStatus(HttpStatus.NOT_FOUND);
        // A signed-in person, even the admin, doesn't get in this way either.
        assertThat(api.get("/api/v1/investigator/problems", admin.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void theKeyOpensNothingElse() {
        assertThat(investigator("/api/v1/admin/problems", KEY)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(investigator("/api/v1/me/profile", KEY)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.post()
                        .uri("/api/v1/investigator/problems")
                        .header(HEADER, KEY)
                        .exchange())
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aPokeIsClaimedOncePerGapAndWhatComesBetweenWaits() {
        // The first note pokes straight away, for the week before.
        List<Map<String, Object>> first = claim(true, false, "2 minutes", "15 minutes");
        assertThat(first).hasSize(1);
        assertThat(first.getFirst().get("reason")).isEqualTo("note");

        // A problem a moment later waits for the gap.
        assertThat(claim(false, true, "2 minutes", "15 minutes")).isEmpty();
        assertThat(ownerJdbc().queryForObject("select problem_pending from app.investigation_poke", Boolean.class))
                .isTrue();

        // Once the gap is up, the next check sends it, from where the last poke was sent.
        Instant lastAt = ownerJdbc()
                .queryForObject("select last_at from app.investigation_poke", Timestamp.class)
                .toInstant();
        List<Map<String, Object>> next = claim(false, false, "0 seconds", "0 seconds");
        assertThat(next).hasSize(1);
        assertThat(next.getFirst().get("reason")).isEqualTo("problem");
        assertThat(((Timestamp) next.getFirst().get("since")).toInstant()).isEqualTo(lastAt);

        // Nothing waiting: nothing to send.
        assertThat(claim(false, false, "0 seconds", "0 seconds")).isEmpty();
    }

    @Test
    void aPokeThatDidntGetThroughIsSentAgainForTheSameWindow() {
        Timestamp since = (Timestamp)
                claim(true, false, "0 seconds", "0 seconds").getFirst().get("since");
        ownerJdbc().queryForObject("select app.investigation_poke_failed(?, 'note')", Object.class, since);

        List<Map<String, Object>> again = claim(false, false, "0 seconds", "0 seconds");
        assertThat(again).hasSize(1);
        assertThat(again.getFirst().get("reason")).isEqualTo("note");
        assertThat(again.getFirst().get("since")).isEqualTo(since);
    }

    @Test
    void theInvestigatorSeesWhetherPokesGetThrough() {
        claim(true, false, "0 seconds", "0 seconds");
        ownerJdbc()
                .queryForObject("select app.investigation_poke_outcome(401, 'authentication_error: x')", Object.class);

        MvcTestResult refused = investigator("/api/v1/investigator/poke", KEY);
        assertThat(refused).hasStatusOk();
        JsonNode state = api.body(refused);
        assertThat(state.get("lastStatus").asInt()).isEqualTo(401);
        assertThat(state.get("lastError").asString()).isEqualTo("authentication_error: x");
        assertThat(state.get("lastAt").isNull()).isFalse();
        assertThat(state.get("lastOkAt").isNull()).isTrue();

        ownerJdbc().queryForObject("select app.investigation_poke_outcome(200, '')", Object.class);
        JsonNode ok = api.body(investigator("/api/v1/investigator/poke", KEY));
        assertThat(ok.get("lastOkAt").isNull()).isFalse();
        assertThat(ok.get("lastError").isNull()).isTrue();

        assertThat(investigator("/api/v1/investigator/poke", null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void thePokeSaysOnlyWhenAndWhatKind() {
        String text = InvestigationPoke.text(new Claim(Instant.parse("2026-12-05T00:30:12.345Z"), "note"));
        assertThat(text)
                .isEqualTo("New reports in Relentless since 2026-12-05T00:30:12Z (UTC), starting with a Something's"
                        + " off note.");
    }

    private List<Map<String, Object>> claim(boolean note, boolean problem, String noteGap, String problemGap) {
        return ownerJdbc()
                .queryForList(
                        "select * from app.investigation_poke_claim(?, ?, ?::interval, ?::interval)",
                        note,
                        problem,
                        noteGap,
                        problemGap);
    }

    private MvcTestResult investigator(String path, String key) {
        var request = mvc.get().uri(path);
        if (key != null) {
            request = request.header(HEADER, key);
        }
        return request.exchange();
    }
}
