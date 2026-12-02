package app.relentless.auth;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Verifies Google ID tokens the way Google documents it: an RS256 signature from one of Google's
 * published keys (fetched and cached), issuer {@code accounts.google.com}, an audience that is one
 * of our client IDs, and not expired.
 *
 * <p>The end-to-end stack has a stand-in instead ({@code e2e} profile, TEST-STRATEGY §5.4).
 *
 * <p>The decoder isn't a bean, so it doesn't replace the access-token decoder in {@link JwtConfig}.
 */
@Component
@Profile("!e2e")
class GoogleJwksIdTokenVerifier implements GoogleIdTokenVerifier {

    static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    private final List<String> clientIds;
    private final JwtDecoder decoder;

    @Autowired
    GoogleJwksIdTokenVerifier(AuthProperties properties, Clock clock) {
        this(
                properties.google().clientIds(),
                NimbusJwtDecoder.withJwkSetUri(properties.google().jwkSetUri())
                        .jwsAlgorithm(SignatureAlgorithm.RS256)
                        .build(),
                clock);
    }

    /** For tests, with a decoder that trusts a test key. */
    GoogleJwksIdTokenVerifier(List<String> clientIds, NimbusJwtDecoder decoder, Clock clock) {
        this.clientIds = List.copyOf(clientIds);
        decoder.setJwtValidator(validator(this.clientIds, clock));
        this.decoder = decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(List<String> clientIds, Clock clock) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(
                timestamps,
                new JwtClaimValidator<Object>(
                        JwtClaimNames.ISS, iss -> iss != null && ISSUERS.contains(iss.toString())),
                new JwtClaimValidator<List<String>>(
                        JwtClaimNames.AUD, aud -> aud != null && aud.stream().anyMatch(clientIds::contains)),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null && !sub.isBlank()));
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        if (clientIds.isEmpty()) {
            throw new GoogleSignInUnavailableException();
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (JwtException e) {
            throw new InvalidGoogleTokenException();
        }
        return new GoogleIdentity(jwt.getSubject(), jwt.getClaimAsString("email"), emailVerified(jwt));
    }

    /** Google sends {@code email_verified} as a boolean, and has sent it as a string. */
    private static boolean emailVerified(Jwt jwt) {
        Object value = jwt.getClaims().get("email_verified");
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }
}
