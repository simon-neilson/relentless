package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/** Boots the app the way {@code java -jar relentless-api.jar --mint-invite} does. */
@ExtendWith(OutputCaptureExtension.class)
class CommandLineIntegrationTest extends IntegrationTest {

    @Test
    void mintInviteNeedsOnlyTheAppDatabaseRole(CapturedOutput output) {
        try (ConfigurableApplicationContext context = RelentlessApplication.commandLine()
                .run(
                        "--mint-invite",
                        "--spring.datasource.url=" + jdbcUrl(),
                        "--spring.datasource.username=relentless_app",
                        "--spring.datasource.password=relentless_app")) {
            assertThat(context.getEnvironment().getActiveProfiles()).contains("cli");
        }

        assertThat(output.getOut()).containsPattern("Invite code: [A-Z0-9]{5}(-[A-Z0-9]{5}){3}");
    }
}
