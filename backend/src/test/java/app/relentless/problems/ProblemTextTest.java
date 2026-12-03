package app.relentless.problems;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Nothing that could be health data or a person's words survives into a problem (FR-ADM-15). */
class ProblemTextTest {

    @Test
    void aDetailLosesNumbersQuotesEmailsAndIds() {
        String out = ProblemText.detail("FormatException: \"82.5 kg\" isn't a number for made-up@example.com"
                + " on 7c9e6679-7425-40de-944b-e07fc1f90ae7 after 3 tries");

        assertThat(out).doesNotContain("82").doesNotContain("kg\"").doesNotContain("example.com");
        assertThat(out).doesNotContain("7c9e6679");
        assertThat(out)
                .contains("FormatException")
                .contains("\"…\"")
                .contains("{id}")
                .contains("# tries");
    }

    @Test
    void aStackKeepsItsCodeLocations() {
        String out = ProblemText.stack("#0      LogChat.send (package:relentless/log_chat.dart:262:7)\n"
                + "#1      parse 1450 kcal (dart:core)");

        assertThat(out).contains("log_chat.dart:262:7").contains("#0").contains("#1");
        assertThat(out).doesNotContain("1450");
    }

    @Test
    void aRouteLosesIdsDatesAndItsQuery() {
        assertThat(ProblemText.route("/api/v1/entries/7c9e6679-7425-40de-944b-e07fc1f90ae7?kcal=450"))
                .isEqualTo("/api/v1/entries/{id}");
        assertThat(ProblemText.route("/log/day/2026-12-03/entry/42")).isEqualTo("/log/day/{date}/entry/{id}");
        assertThat(ProblemText.route("/goals/82.5#top")).isEqualTo("/goals/{id}");
    }

    @Test
    void aBuildAndAMethodAreOnlyWhatTheySayTheyAre() {
        assertThat(ProblemText.build("0.1.0+29411234 a1b2c3d<script>")).isEqualTo("0.1.0+29411234 a1b2c3dscript");
        assertThat(ProblemText.method("post")).isEqualTo("POST");
        assertThat(ProblemText.method("DROP TABLE")).isEmpty();
    }
}
