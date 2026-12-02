package app.relentless.e2e;

import app.relentless.auth.GoogleIdTokenVerifier;
import app.relentless.auth.GoogleIdentity;
import app.relentless.auth.InvalidGoogleTokenException;
import java.util.Locale;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stands in for Google in the end-to-end stack (TEST-STRATEGY §5.4), so a browser test or the app's
 * contract tests can sign in without a Google account. A token is {@code e2e|<subject>}, and the
 * account's email is made from the subject on a reserved test domain. Anything else is refused.
 */
@Component
@Profile(E2eGuard.PROFILE)
final class E2eGoogleIdTokens implements GoogleIdTokenVerifier {

    static final String PREFIX = "e2e|";
    static final String EMAIL_DOMAIN = "@e2e.example.test";

    E2eGoogleIdTokens(Environment environment) {
        E2eGuard.refuseProd(environment);
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        if (idToken == null || !idToken.startsWith(PREFIX)) {
            throw new InvalidGoogleTokenException();
        }
        String subject = idToken.substring(PREFIX.length());
        if (!subject.matches("[A-Za-z0-9-]{1,64}")) {
            throw new InvalidGoogleTokenException();
        }
        return new GoogleIdentity(subject, subject.toLowerCase(Locale.ROOT) + EMAIL_DOMAIN, true);
    }
}
