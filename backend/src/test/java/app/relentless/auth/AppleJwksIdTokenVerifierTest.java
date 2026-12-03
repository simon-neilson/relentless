package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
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

/** The checks Apple asks for on an ID token, against a key made for the test instead of Apple's. */
class AppleJwksIdTokenVerifierTest {

    private static final String BUNDLE_ID = "app.relentless";
    private static final String ISSUER = "https://appleid.apple.com";
    private static final String RAW_NONCE = "a-random-nonce-made-by-the-app";
    private static final Instant NOW = Instant.parse("2026-12-03T02:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final KeyPair apple = rsaKeyPair();
    private final AppleJwksIdTokenVerifier verifier = verifierTrusting(apple, List.of(BUNDLE_ID));

    @Test
    void aValidTokenGivesTheAppleAccount() {
        AppleIdentity identity = verifier.verify(token(apple, claims -> {}), RAW_NONCE);

        assertThat(identity.subject()).isEqualTo("000123.abcdef.0456");
        assertThat(identity.audience()).isEqualTo(BUNDLE_ID);
        assertThat(identity.email()).isEqualTo("someone@example.com");
        assertThat(identity.emailVerified()).isTrue();
        assertThat(identity.privateRelay()).isFalse();
    }

    @Test
    void theNonceMustBeTheOneTheAppMade() {
        String token = token(apple, claims -> {});

        assertThatThrownBy(() -> verifier.verify(token, "another-nonce"))
                .isInstanceOf(InvalidAppleTokenException.class);
        assertThatThrownBy(() -> verifier.verify(token, "")).isInstanceOf(InvalidAppleTokenException.class);
        assertThatThrownBy(() -> verifier.verify(token, null)).isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void aTokenWithoutANonceIsRefused() {
        assertThatThrownBy(() ->
                        verifier.verify(token(apple, claims -> claims.claims(c -> c.remove("nonce"))), RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void theNonceIsTheLowerCaseHexOfItsSha256() {
        assertThat(AppleJwksIdTokenVerifier.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void privateRelayAddressesAreMarked() {
        AppleIdentity flagged = verifier.verify(
                token(
                        apple,
                        claims -> claims.claim("email", "x1y2z3@privaterelay.appleid.com")
                                .claim("is_private_email", "true")),
                RAW_NONCE);
        AppleIdentity byDomain = verifier.verify(
                token(apple, claims -> claims.claim("email", "x1y2z3@PrivateRelay.AppleID.com")), RAW_NONCE);

        assertThat(flagged.privateRelay()).isTrue();
        assertThat(byDomain.privateRelay()).isTrue();
    }

    @Test
    void appleSendsItsYesAndNoClaimsAsStringsOrBooleans() {
        assertThat(verifier.verify(token(apple, claims -> claims.claim("email_verified", true)), RAW_NONCE)
                        .emailVerified())
                .isTrue();
        assertThat(verifier.verify(token(apple, claims -> claims.claim("email_verified", "false")), RAW_NONCE)
                        .emailVerified())
                .isFalse();
    }

    @Test
    void tokensForAnotherAppAreRefused() {
        assertThatThrownBy(() -> verifier.verify(
                        token(apple, claims -> claims.audience(List.of("com.example.other"))), RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void tokensFromAnotherIssuerAreRefused() {
        assertThatThrownBy(
                        () -> verifier.verify(token(apple, claims -> claims.issuer("https://evil.example")), RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void expiredTokensAreRefused() {
        assertThatThrownBy(() -> verifier.verify(
                        token(
                                apple,
                                claims ->
                                        claims.issuedAt(NOW.minusSeconds(7200)).expiresAt(NOW.minusSeconds(3600))),
                        RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void tokensSignedWithAnotherKeyAreRefused() {
        assertThatThrownBy(() -> verifier.verify(token(rsaKeyPair(), claims -> {}), RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void garbageIsRefused() {
        assertThatThrownBy(() -> verifier.verify("not.a.jwt", RAW_NONCE))
                .isInstanceOf(InvalidAppleTokenException.class);
    }

    @Test
    void withoutABundleIdAppleSignInIsUnavailable() {
        AppleJwksIdTokenVerifier unconfigured = verifierTrusting(apple, List.of());

        assertThatThrownBy(() -> unconfigured.verify(token(apple, claims -> {}), RAW_NONCE))
                .isInstanceOf(AppleSignInUnavailableException.class);
    }

    private static AppleJwksIdTokenVerifier verifierTrusting(KeyPair key, List<String> clientIds) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) key.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        return new AppleJwksIdTokenVerifier(clientIds, ISSUER, decoder, CLOCK);
    }

    private static String token(KeyPair key, Consumer<JwtClaimsSet.Builder> adjust) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(BUNDLE_ID))
                .subject("000123.abcdef.0456")
                .issuedAt(NOW.minusSeconds(60))
                .expiresAt(NOW.plusSeconds(3540))
                .claim("nonce", AppleJwksIdTokenVerifier.sha256Hex(RAW_NONCE))
                .claim("nonce_supported", true)
                .claim("email", "someone@example.com")
                .claim("email_verified", "true");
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
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
