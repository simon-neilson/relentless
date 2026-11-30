package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** The checks Google asks for on an ID token, against a key made for the test instead of Google's. */
class GoogleJwksIdTokenVerifierTest {

    private static final String CLIENT_ID = "test-web-client.apps.googleusercontent.com";
    private static final Instant NOW = Instant.parse("2026-11-30T05:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final KeyPair google = rsaKeyPair();
    private final GoogleJwksIdTokenVerifier verifier = verifierTrusting(google, List.of(CLIENT_ID));

    @Test
    void aValidTokenGivesTheGoogleAccount() {
        GoogleIdentity identity = verifier.verify(token(google, claims -> {}));

        assertThat(identity.subject()).isEqualTo("1234567890");
        assertThat(identity.email()).isEqualTo("someone@example.com");
        assertThat(identity.emailVerified()).isTrue();
    }

    @Test
    void bothOfGooglesIssuerSpellingsAreAccepted() {
        assertThat(verifier.verify(token(google, claims -> claims.issuer("accounts.google.com"))))
                .isNotNull();
    }

    @Test
    void emailVerifiedMayBeAString() {
        assertThat(verifier.verify(token(google, claims -> claims.claim("email_verified", "true")))
                        .emailVerified())
                .isTrue();
        assertThat(verifier.verify(token(google, claims -> claims.claim("email_verified", false)))
                        .emailVerified())
                .isFalse();
    }

    @Test
    void tokensForAnotherAppAreRefused() {
        assertThatThrownBy(() -> verifier.verify(token(google, claims -> claims.audience(List.of("another-app")))))
                .isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void tokensFromAnotherIssuerAreRefused() {
        assertThatThrownBy(() -> verifier.verify(token(google, claims -> claims.issuer("https://evil.example"))))
                .isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void expiredTokensAreRefused() {
        assertThatThrownBy(() -> verifier.verify(token(
                        google,
                        claims -> claims.issuedAt(NOW.minusSeconds(7200)).expiresAt(NOW.minusSeconds(3600)))))
                .isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void tokensSignedWithAnotherKeyAreRefused() {
        assertThatThrownBy(() -> verifier.verify(token(rsaKeyPair(), claims -> {})))
                .isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void garbageIsRefused() {
        assertThatThrownBy(() -> verifier.verify("not.a.jwt")).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void withoutAClientIdGoogleSignInIsUnavailable() {
        GoogleJwksIdTokenVerifier unconfigured = verifierTrusting(google, List.of());

        assertThatThrownBy(() -> unconfigured.verify(token(google, claims -> {})))
                .isInstanceOf(GoogleSignInUnavailableException.class);
    }

    private static GoogleJwksIdTokenVerifier verifierTrusting(KeyPair key, List<String> clientIds) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) key.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        return new GoogleJwksIdTokenVerifier(clientIds, decoder, CLOCK);
    }

    private static String token(KeyPair key, Consumer<JwtClaimsSet.Builder> adjust) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("https://accounts.google.com")
                .audience(List.of(CLIENT_ID))
                .subject("1234567890")
                .issuedAt(NOW.minusSeconds(60))
                .expiresAt(NOW.plusSeconds(3540))
                .claim("azp", "android-client.apps.googleusercontent.com")
                .claim("email", "someone@example.com")
                .claim("email_verified", true);
        adjust.accept(claims);
        RSAKey jwk = new RSAKey.Builder((RSAPublicKey) key.getPublic())
                .privateKey((RSAPrivateKey) key.getPrivate())
                .keyID("test-key")
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)))
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(SignatureAlgorithm.RS256)
                                .keyId("test-key")
                                .build(),
                        claims.build()))
                .getTokenValue();
    }

    private static KeyPair rsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
