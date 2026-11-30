package app.relentless.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Stands in for Google in integration tests, so no test calls Google. A token is
 * {@code fake-google|<subject>|<email>|<verified>}, made by {@link #token}; anything else is
 * refused. {@link GoogleJwksIdTokenVerifierTest} covers the real verifier.
 */
public final class FakeGoogleIdTokens implements GoogleIdTokenVerifier {

    private static final String PREFIX = "fake-google";

    public static String token(String subject, String email) {
        return token(subject, email, true);
    }

    public static String token(String subject, String email, boolean emailVerified) {
        return String.join("|", PREFIX, subject, email, Boolean.toString(emailVerified));
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        String[] parts = idToken.split("\\|", -1);
        if (parts.length != 4 || !parts[0].equals(PREFIX)) {
            throw new InvalidGoogleTokenException();
        }
        return new GoogleIdentity(parts[1], parts[2].isEmpty() ? null : parts[2], Boolean.parseBoolean(parts[3]));
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        GoogleIdTokenVerifier fakeGoogleIdTokens() {
            return new FakeGoogleIdTokens();
        }
    }
}
