package app.relentless.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.util.StringUtils;

/**
 * Verifies Apple ID tokens the way Apple documents it: an RS256 signature from one of Apple's
 * published keys (fetched and cached), issuer {@code https://appleid.apple.com}, an audience that is
 * our bundle ID or the Services ID of Apple's web sign-in (D58), not expired, and a {@code nonce} claim that is the SHA-256 of the nonce the app
 * made, so a token can't be replayed.
 *
 * <p>The decoder isn't a bean, so it doesn't replace the access-token decoder in {@link JwtConfig}.
 */
@Component
class AppleJwksIdTokenVerifier implements AppleIdTokenVerifier {

    private final List<String> clientIds;
    private final JwtDecoder decoder;

    @Autowired
    AppleJwksIdTokenVerifier(AuthProperties properties, Clock clock) {
        this(
                properties.apple().audiences(),
                properties.apple().issuer(),
                NimbusJwtDecoder.withJwkSetUri(properties.apple().jwkSetUri())
                        .jwsAlgorithm(SignatureAlgorithm.RS256)
                        .build(),
                clock);
    }

    /** For tests, with a decoder that trusts a test key. */
    AppleJwksIdTokenVerifier(List<String> clientIds, String issuer, NimbusJwtDecoder decoder, Clock clock) {
        this.clientIds = List.copyOf(clientIds);
        decoder.setJwtValidator(validator(this.clientIds, issuer, clock));
        this.decoder = decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(List<String> clientIds, String issuer, Clock clock) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(
                timestamps,
                new JwtClaimValidator<Object>(JwtClaimNames.ISS, iss -> iss != null && issuer.equals(iss.toString())),
                new JwtClaimValidator<List<String>>(
                        JwtClaimNames.AUD, aud -> aud != null && aud.stream().anyMatch(clientIds::contains)),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null && !sub.isBlank()));
    }

    @Override
    public AppleIdentity verify(String identityToken, String rawNonce) {
        if (clientIds.isEmpty()) {
            throw new AppleSignInUnavailableException();
        }
        if (!StringUtils.hasText(rawNonce)) {
            throw new InvalidAppleTokenException();
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(identityToken);
        } catch (JwtException e) {
            throw new InvalidAppleTokenException();
        }
        String nonce = jwt.getClaimAsString("nonce");
        if (nonce == null
                || !MessageDigest.isEqual(
                        nonce.getBytes(StandardCharsets.UTF_8),
                        sha256Hex(rawNonce).getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidAppleTokenException();
        }
        List<String> audiences = jwt.getAudience();
        if (audiences == null) {
            throw new InvalidAppleTokenException();
        }
        String audience =
                audiences.stream().filter(clientIds::contains).findFirst().orElseThrow(InvalidAppleTokenException::new);
        String email = jwt.getClaimAsString("email");
        boolean privateRelay = isTrue(jwt, "is_private_email")
                || (email != null && email.toLowerCase(Locale.ROOT).endsWith(AppleIdentity.RELAY_DOMAIN));
        return new AppleIdentity(jwt.getSubject(), audience, email, isTrue(jwt, "email_verified"), privateRelay);
    }

    /** The SHA-256 of the raw nonce, in lower-case hex, as the app gives it to Apple. */
    static String sha256Hex(String rawNonce) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(rawNonce.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this Java runtime", e);
        }
    }

    /** Apple sends its yes/no claims as booleans or as the strings "true" and "false". */
    private static boolean isTrue(Jwt jwt, String claim) {
        Object value = jwt.getClaims().get(claim);
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }
}
