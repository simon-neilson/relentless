package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentProperties;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.Emails;
import app.relentless.user.ProfileDefaults;
import java.io.PrintStream;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Command-line tool that makes the account the after-deploy check signs in with (TEST-STRATEGY
 * §5.7, D41), or gives it a new password.
 *
 * <pre>
 * java -jar relentless-api.jar --make-check-account [--email=deploy-check@relentless.invalid]
 * </pre>
 *
 * The account is made up: it signs in with a password, holds no data, and has agreed to the terms,
 * privacy policy and health data only, never to AI processing, so a check can't call Claude. The
 * password is printed once to the terminal and never logged; store it as the GitHub secret the
 * check reads, then forget it. Running it again replaces the password. See backend/README.md.
 */
@Component
@Profile(MintInviteCommand.PROFILE)
public class CheckAccountCommand implements ApplicationRunner {

    static final String OPTION = "make-check-account";
    static final String EMAIL_OPTION = "email";
    static final String DEFAULT_EMAIL = "deploy-check@relentless.invalid";
    private static final List<ConsentKind> AGREED =
            List.of(ConsentKind.TERMS, ConsentKind.PRIVACY, ConsentKind.HEALTH_DATA);

    private final AuthLookup lookup;
    private final AppUserRepository users;
    private final RowLevelSecurity rowLevelSecurity;
    private final PasswordEncoder passwords;
    private final ConsentService consents;
    private final ConsentProperties consentVersions;
    private final ProfileDefaults profileDefaults;
    private final AuditService audit;
    private final TransactionTemplate transactions;
    private final SecureRandom random = new SecureRandom();
    private final PrintStream out = System.out;

    CheckAccountCommand(
            AuthLookup lookup,
            AppUserRepository users,
            RowLevelSecurity rowLevelSecurity,
            PasswordEncoder passwords,
            ConsentService consents,
            ConsentProperties consentVersions,
            ProfileDefaults profileDefaults,
            AuditService audit,
            TransactionTemplate transactions) {
        this.lookup = lookup;
        this.users = users;
        this.rowLevelSecurity = rowLevelSecurity;
        this.passwords = passwords;
        this.consents = consents;
        this.consentVersions = consentVersions;
        this.profileDefaults = profileDefaults;
        this.audit = audit;
        this.transactions = transactions;
    }

    public static boolean isRequested(String[] args) {
        return Arrays.asList(args).contains("--" + OPTION);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption(OPTION)) {
            return;
        }
        List<String> given = args.getOptionValues(EMAIL_OPTION);
        String email = Emails.normalize(given == null || given.isEmpty() ? DEFAULT_EMAIL : given.getFirst());
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        boolean made = Boolean.TRUE.equals(transactions.execute(status -> save(email, password)));
        out.println();
        out.println((made ? "Made the check account " : "New password for the check account ") + email);
        out.println("Password: " + password);
        out.println("Store both as GitHub secrets CHECK_ACCOUNT_EMAIL and CHECK_ACCOUNT_PASSWORD, then forget them.");
        out.println();
    }

    /** True when the account was made now; false when it existed and only its password changed. */
    private boolean save(String email, String password) {
        UUID existing = lookup.userIdByEmail(email).orElse(null);
        if (existing != null) {
            rowLevelSecurity.bindUser(existing);
            AppUser user = users.findById(existing).orElseThrow();
            user.changePasswordHash(passwords.encode(password));
            users.flush();
            audit.record(existing, AuditActor.ADMIN, AuditAction.AUTH_PASSWORD_CHANGED, "app_user", existing);
            return false;
        }
        UUID id = UUID.randomUUID();
        rowLevelSecurity.bindUser(id);
        AppUser user = new AppUser(id, email, null, "UTC", profileDefaults.units(), profileDefaults.weekStart());
        user.changePasswordHash(passwords.encode(password));
        users.saveAndFlush(user);
        for (ConsentKind kind : AGREED) {
            consents.grantBound(id, kind, consentVersions.currentVersion(kind));
        }
        audit.record(id, AuditActor.ADMIN, AuditAction.AUTH_REGISTERED, "app_user", id);
        return true;
    }
}
