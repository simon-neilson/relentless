package app.relentless.auth;

import java.io.PrintStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Command-line tool that mints an invite code, for the owner's first account and later ones.
 *
 * <pre>
 * java -jar relentless-api.jar --mint-invite [--valid-days=7] [--manager]
 * </pre>
 *
 * It needs only the database settings, and prints the code once to the terminal. The code is never
 * logged and only its hash is stored. {@code --manager} makes a manager invite: the account made with
 * it is a manager (SPEC FR-SHR-01). See backend/README.md.
 */
@Component
@Profile(MintInviteCommand.PROFILE)
public class MintInviteCommand implements ApplicationRunner {

    public static final String PROFILE = "cli";
    static final String OPTION = "mint-invite";
    static final String VALID_DAYS_OPTION = "valid-days";
    static final String MANAGER_OPTION = "manager";

    private final InviteService invites;
    private final AuthProperties properties;
    private final PrintStream out;

    MintInviteCommand(InviteService invites, AuthProperties properties) {
        this.invites = invites;
        this.properties = properties;
        this.out = System.out;
    }

    public static boolean isRequested(String[] args) {
        return Arrays.asList(args).contains("--" + OPTION);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption(OPTION)) {
            return;
        }
        List<String> days = args.getOptionValues(VALID_DAYS_OPTION);
        Duration validFor = days == null || days.isEmpty()
                ? properties.inviteTtl()
                : Duration.ofDays(Long.parseLong(days.getFirst()));
        boolean manager = args.containsOption(MANAGER_OPTION);
        InviteService.MintedInvite invite = invites.mint(validFor, manager);
        out.println();
        out.println("Invite code: " + invite.code());
        out.println("Valid until: " + invite.expiresAt());
        out.println("It works once. Enter it in the app to create the account.");
        if (manager) {
            out.println("The account made with it is a manager.");
        }
        out.println();
    }
}
