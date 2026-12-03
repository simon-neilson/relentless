package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** The owner makes the account the after-deploy check signs in with (TEST-STRATEGY §5.7). */
@ExtendWith(OutputCaptureExtension.class)
class CheckAccountCommandIntegrationTest extends IntegrationTest {

    private static final Pattern PASSWORD = Pattern.compile("Password: (\\S+)");

    @Autowired
    private org.springframework.beans.factory.config.AutowireCapableBeanFactory beans;

    private CheckAccountCommand command;

    @org.junit.jupiter.api.BeforeEach
    void command() {
        // The command only exists in the cli profile; build it from the app's own beans.
        command = beans.createBean(CheckAccountCommand.class);
    }

    @Test
    void makesAnAccountThatSignsInAndReadsWithoutAiConsent(CapturedOutput output) {
        String email = TestApi.uniqueEmail();

        command.run(new DefaultApplicationArguments("--make-check-account", "--email=" + email));
        String password = password(output, 0);

        assertThat(output.getOut()).contains("Made the check account " + email);
        var login = api.login(email, password);
        assertThat(login).hasStatusOk();
        String token = api.body(login).get("accessToken").asString();
        assertThat(api.get("/api/v1/health", token)).hasStatusOk();
        JsonNode consents = api.body(api.get("/api/v1/me/consents", token)).get("consents");
        assertThat(consents.valueStream()
                        .filter(c -> c.get("kind").asString().equals("AI_PROCESSING"))
                        .map(c -> c.path("current").asBoolean(false))
                        .findFirst()
                        .orElse(false))
                .isFalse();
    }

    @Test
    void runningItAgainReplacesThePassword(CapturedOutput output) {
        String email = TestApi.uniqueEmail();
        command.run(new DefaultApplicationArguments("--make-check-account", "--email=" + email));
        String first = password(output, 0);

        command.run(new DefaultApplicationArguments("--make-check-account", "--email=" + email));
        String second = password(output, 1);

        assertThat(output.getOut()).contains("New password for the check account " + email);
        assertThat(second).isNotEqualTo(first);
        assertThat(api.login(email, first)).hasStatus4xxClientError();
        assertThat(api.login(email, second)).hasStatusOk();
    }

    @Test
    void isOnlyRequestedByItsFlag() {
        assertThat(CheckAccountCommand.isRequested(new String[] {"--make-check-account"}))
                .isTrue();
        assertThat(CheckAccountCommand.isRequested(new String[] {"--mint-invite"}))
                .isFalse();
    }

    private static String password(CapturedOutput output, int index) {
        Matcher m = PASSWORD.matcher(output.getOut());
        for (int i = 0; i <= index; i++) {
            assertThat(m.find()).isTrue();
        }
        return m.group(1);
    }
}
