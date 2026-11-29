package app.relentless.auth;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/**
 * Access tokens are JWTs signed with HMAC-SHA512 using {@code JWT_SIGNING_KEY} (from Secret
 * Manager). The same key signs and verifies, since this API is both issuer and resource server.
 */
@Configuration
class JwtConfig {

    static final MacAlgorithm ALGORITHM = MacAlgorithm.HS512;
    private static final int MIN_KEY_BYTES = 64;
    private static final String KEY_ALGORITHM = "HmacSHA512";
    private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    @Bean
    SecretKey jwtSigningKey(AuthProperties properties) {
        AuthProperties.JwtSettings jwt = properties.jwt();
        if (StringUtils.hasText(jwt.signingKey())) {
            return new SecretKeySpec(decodeKey(jwt.signingKey()), KEY_ALGORITHM);
        }
        if (!jwt.allowEphemeralKey()) {
            throw new IllegalStateException("JWT_SIGNING_KEY is not set");
        }
        log.warn("JWT_SIGNING_KEY is not set, so this run uses a random key; tokens stop working on restart");
        byte[] key = new byte[MIN_KEY_BYTES];
        RANDOM.nextBytes(key);
        return new SecretKeySpec(key, KEY_ALGORITHM);
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
        return NimbusJwtEncoder.withSecretKey(jwtSigningKey)
                .algorithm(ALGORITHM)
                .build();
    }

    /** Checks signature, expiry (with the app clock), issuer, audience, and that the session is live. */
    @Bean
    JwtDecoder jwtDecoder(
            SecretKey jwtSigningKey, AuthProperties properties, SessionValidator sessionValidator, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
                .macAlgorithm(ALGORITHM)
                .build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setClock(clock);
        String audience = properties.jwt().audience();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                timestamps,
                new JwtIssuerValidator(properties.jwt().issuer()),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience)),
                sessionValidator));
        return decoder;
    }

    private static byte[] decodeKey(String encoded) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encoded.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT_SIGNING_KEY must be base64-encoded");
        }
        if (key.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("JWT_SIGNING_KEY must decode to at least " + MIN_KEY_BYTES + " bytes");
        }
        return key;
    }
}
