package app.relentless.coach.proposals;

import static app.relentless.coach.support.CoachTesting.activeSection;
import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static app.relentless.coach.support.CoachTesting.section;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Coach-proposed context edits: never applied without the user's approval (FR-CTX-08). */
class ProposalsIntegrationTest extends IntegrationTest {

    private static final String PROPOSALS = "/api/v1/context/proposals";
    private static final String GOALS = "Phase one: get to 94 kg by December.";

    @Autowired
    private RecordedClaudeGateway claude;

    @Autowired
    private ProposalService proposals;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = consentedUser(api);
        activeSection(api, user, "goals_phases", GOALS);
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).isZero();
    }

    @Test
    void theCoachProposesAnEditThatWaitsForTheUser() {
        claude.play("ask-propose");

        JsonNode answer = last(events(
                        api,
                        json,
                        api.post(
                                "/api/v1/coach/questions",
                                user.accessToken(),
                                Map.of("question", "I hit 94 kg! What now?"))))
                .data();

        assertThat(answer.get("proposals")).hasSize(1);
        // Nothing has changed in the context yet.
        assertThat(section(api, user, "goals_phases").get("bodyMd").stringValue())
                .isEqualTo(GOALS);
        JsonNode pending = api.body(api.get(PROPOSALS + "?status=PENDING", user.accessToken()))
                .get("proposals");
        assertThat(pending).singleElement().satisfies(p -> {
            assertThat(p.get("id").stringValue())
                    .isEqualTo(answer.get("proposals").get(0).stringValue());
            assertThat(p.get("sectionType").stringValue()).isEqualTo("goals_phases");
            assertThat(p.get("currentBodyMd").stringValue()).isEqualTo(GOALS);
            assertThat(p.get("proposedBodyMd").stringValue()).startsWith("Phase one is done");
            assertThat(p.get("reason").stringValue()).contains("phase one");
            assertThat(p.get("sourceOutputId").stringValue())
                    .isEqualTo(answer.get("id").stringValue());
        });
        String stored = ownerJdbc()
                .queryForObject("select body_md from app.context_proposal where user_id = ?", String.class, user.id());
        assertThat(stored).startsWith("v1.").doesNotContain("Phase");
    }

    @Test
    void acceptingMakesItANewVersionOfTheSection() {
        UUID id = propose("Phase two: get to 90 kg by March.");
        int before = section(api, user, "goals_phases").get("version").intValue();

        JsonNode accepted = api.body(api.post(PROPOSALS + "/" + id + "/accept", user.accessToken(), null));

        assertThat(accepted.get("status").stringValue()).isEqualTo("ACCEPTED");
        JsonNode goals = section(api, user, "goals_phases");
        assertThat(goals.get("bodyMd").stringValue()).isEqualTo("Phase two: get to 90 kg by March.");
        assertThat(goals.get("version").intValue()).isEqualTo(before + 1);
        assertThat(api.post(PROPOSALS + "/" + id + "/accept", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void onlySomeOfTheChangesCanBeAccepted() {
        UUID id = propose("Phase two: get to 90 kg by March.\nNo alcohol at all.");

        api.post(
                PROPOSALS + "/" + id + "/accept",
                user.accessToken(),
                Map.of("bodyMd", "Phase two: get to 90 kg by March."));

        assertThat(section(api, user, "goals_phases").get("bodyMd").stringValue())
                .isEqualTo("Phase two: get to 90 kg by March.");
    }

    @Test
    void rejectingLeavesTheSectionAsItWas() {
        UUID id = propose("Something else entirely.");

        assertThat(api.body(api.post(PROPOSALS + "/" + id + "/reject", user.accessToken(), null))
                        .get("status")
                        .stringValue())
                .isEqualTo("REJECTED");
        assertThat(section(api, user, "goals_phases").get("bodyMd").stringValue())
                .isEqualTo(GOALS);
    }

    @Test
    void aSectionChangedSinceCantTakeTheProposal() {
        UUID id = propose("Phase two: get to 90 kg by March.");
        activeSection(api, user, "goals_phases", "I changed this myself.");

        assertThat(api.post(PROPOSALS + "/" + id + "/accept", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(section(api, user, "goals_phases").get("bodyMd").stringValue())
                .isEqualTo("I changed this myself.");
    }

    @Test
    void aNewerProposalReplacesOneStillPending() {
        UUID first = propose("First idea.");
        UUID second = propose("Second idea.");

        JsonNode all = api.body(api.get(PROPOSALS, user.accessToken())).get("proposals");
        assertThat(all.findValuesAsString("status")).containsExactly("PENDING", "SUPERSEDED");
        assertThat(all.get(0).get("id").stringValue()).isEqualTo(second.toString());
        assertThat(api.post(PROPOSALS + "/" + first + "/accept", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void theCoachIsToldWhatsWrongWithABadProposal() {
        assertThat(proposals.propose(user.id(), "no_such_type", "x", "y", null).problem())
                .contains("no section");
        assertThat(proposals
                        .propose(user.id(), "goals_phases", GOALS, "same", null)
                        .problem())
                .contains("as it is now");
        assertThat(proposals
                        .propose(user.id(), "goals_phases", "New.", " ", null)
                        .problem())
                .contains("reason");
    }

    @Test
    void anotherUserCantActOnIt() {
        UUID id = propose("Phase two.");
        TestUser other = consentedUser(api);

        assertThat(api.post(PROPOSALS + "/" + id + "/accept", other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get(PROPOSALS, other.accessToken())).get("proposals"))
                .isEmpty();
    }

    @Test
    void proposalsAreInTheExport() {
        propose("Phase two.");

        JsonNode exported = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("contextProposals");

        assertThat(exported)
                .singleElement()
                .satisfies(
                        p -> assertThat(p.get("proposedBodyMd").stringValue()).isEqualTo("Phase two."));
    }

    private UUID propose(String body) {
        ProposalService.Result result = proposals.propose(user.id(), "goals_phases", body, "Because.", null);
        assertThat(result.problem()).isNull();
        return result.id();
    }
}
