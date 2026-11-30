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

/** The owner mints the first invite from the command line, then registers with it. */
@ExtendWith(OutputCaptureExtension.class)
class MintInviteCommandIntegrationTest extends IntegrationTest {

    private static final Pattern CODE = Pattern.compile("Invite code: (\\S+)");

    @Autowired
    private InviteService invites;

    @Autowired
    private AuthProperties properties;

    @Test
    void printsAnInviteThatRegistersAnAccount(CapturedOutput output) {
        new MintInviteCommand(invites, properties)
                .run(new DefaultApplicationArguments("--mint-invite", "--valid-days=2"));

        Matcher code = CODE.matcher(output.getOut());
        assertThat(code.find()).isTrue();
        assertThat(api.signInWithGoogle(
                        FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail()), code.group(1)))
                .hasStatusOk();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.audit_event where actor = 'ADMIN' and action = 'INVITE_CREATED'",
                                Integer.class))
                .isPositive();
    }

    @Test
    void isOnlyRequestedByItsFlag() {
        assertThat(MintInviteCommand.isRequested(new String[] {"--mint-invite"}))
                .isTrue();
        assertThat(MintInviteCommand.isRequested(new String[] {"--spring.profiles.active=local"}))
                .isFalse();
    }
}
