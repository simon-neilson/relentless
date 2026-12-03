package app.relentless.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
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
 * Verifies Microsoft ID tokens from the identity platform's {@code common} endpoint (D59): an RS256
 * signature from one of Microsoft's published keys (fetched and cached), an audience that is our
 * client ID, not expired, the nonce that was sent, and an issuer that is {@code
 * https://login.microsoftonline.com/{tid}/v2.0} for the token's own tenant, as Microsoft documents
 * for apps that accept any tenant.
 *
 * <p>The account is keyed on {@code tid} and {@code oid}, never the email. The email is trusted only
 * for a personal Microsoft account, or when {@code xms_edov} says the organisation owns its domain.
 *
 * <p>The decoder isn't a bean, so it doesn't replace the access-token decoder in {@link JwtConfig}.
 */
@Component
class MicrosoftJwksIdTokenVerifier implements MicrosoftIdTokenVerifier {

    static final String ISSUER_PREFIX = "https://login.microsoftonline.com/";
    static final String ISSUER_SUFFIX = "/v2.0";

    private final String clientId;
    private final String consumerTenantId;
    private final JwtDecoder decoder;

    @Autowired
    MicrosoftJwksIdTokenVerifier(AuthProperties properties, Clock clock) {
        this(
                properties.microsoft().clientId(),
                properties.microsoft().consumerTenantId(),
                NimbusJwtDecoder.withJwkSetUri(properties.microsoft().jwkSetUri())
                        .jwsAlgorithm(SignatureAlgorithm.RS256)
                        .build(),
                clock);
    }

    /** For tests, with a decoder that trusts a test key. */
    MicrosoftJwksIdTokenVerifier(String clientId, String consumerTenantId, NimbusJwtDecoder decoder, Clock clock) {
        this.clientId = clientId == null ? "" : clientId.strip();
        this.consumerTenantId = consumerTenantId;
        decoder.setJwtValidator(validator(this.clientId, clock));
        this.decoder = decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(String clientId, Clock clock) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(
                timestamps,
                MicrosoftJwksIdTokenVerifier::issuerMatchesTenant,
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(clientId)));
    }

    /** The issuer must name the token's own tenant, so one tenant can't pass as another. */
    private static OAuth2TokenValidatorResult issuerMatchesTenant(Jwt jwt) {
        String tenant = jwt.getClaimAsString("tid");
        Object issuer = jwt.getClaims().get(JwtClaimNames.ISS);
        boolean ok = StringUtils.hasText(tenant)
                && issuer != null
                && issuer.toString().equals(ISSUER_PREFIX + tenant + ISSUER_SUFFIX);
        return ok
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong issuer", null));
    }

    @Override
    public MicrosoftIdentity verify(String idToken, String nonce) {
        if (clientId.isEmpty()) {
            throw new MicrosoftSignInUnavailableException();
        }
        if (!StringUtils.hasText(idToken) || !StringUtils.hasText(nonce)) {
            throw new InvalidMicrosoftTokenException();
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (JwtException e) {
            throw new InvalidMicrosoftTokenException();
        }
        String claimed = jwt.getClaimAsString("nonce");
        if (claimed == null
                || !MessageDigest.isEqual(
                        claimed.getBytes(StandardCharsets.UTF_8), nonce.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidMicrosoftTokenException();
        }
        String tenant = jwt.getClaimAsString("tid");
        String objectId = jwt.getClaimAsString("oid");
        if (!StringUtils.hasText(objectId)) {
            throw new InvalidMicrosoftTokenException();
        }
        String email = jwt.getClaimAsString("email");
        boolean verified =
                StringUtils.hasText(email) && (consumerTenantId.equalsIgnoreCase(tenant) || isTrue(jwt, "xms_edov"));
        return new MicrosoftIdentity(tenant + "/" + objectId, email, verified);
    }

    /** Microsoft sends its yes/no claims as booleans, and has sent some as strings or 1. */
    private static boolean isTrue(Jwt jwt, String claim) {
        Object value = jwt.getClaims().get(claim);
        return Boolean.TRUE.equals(value) || "true".equals(value) || "1".equals(String.valueOf(value));
    }
}
