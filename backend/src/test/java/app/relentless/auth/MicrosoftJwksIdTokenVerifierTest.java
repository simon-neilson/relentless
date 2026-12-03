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

/** The checks Microsoft documents for an ID token from any tenant, against a key made for the test. */
class MicrosoftJwksIdTokenVerifierTest {

    private static final String CLIENT_ID = "00000000-aaaa-bbbb-cccc-000000000001";
    private static final String CONSUMERS = "9188040d-6c67-4c5b-b112-36a304b66dad";
    private static final String WORK_TENANT = "11111111-2222-3333-4444-555555555555";
    private static final String NONCE = "a-random-nonce";
    private static final Instant NOW = Instant.parse("2026-12-03T02:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final KeyPair microsoft = rsaKeyPair();
    private final MicrosoftJwksIdTokenVerifier verifier = verifierTrusting(microsoft, CLIENT_ID);

    @Test
    void aPersonalAccountIsKeyedOnTenantAndObjectIdAndItsEmailIsTrusted() {
        MicrosoftIdentity identity = verifier.verify(token(microsoft, CONSUMERS, claims -> {}), NONCE);

        assertThat(identity.subject()).isEqualTo(CONSUMERS + "/object-1");
        assertThat(identity.email()).isEqualTo("someone@example.com");
        assertThat(identity.emailVerified()).isTrue();
    }

    @Test
    void aWorkAccountsEmailIsTrustedOnlyWhenItsDomainIsVerified() {
        assertThat(verifier.verify(token(microsoft, WORK_TENANT, claims -> {}), NONCE)
                        .emailVerified())
                .isFalse();
        assertThat(verifier.verify(token(microsoft, WORK_TENANT, claims -> claims.claim("xms_edov", true)), NONCE)
                        .emailVerified())
                .isTrue();
    }

    @Test
    void noEmailMeansNothingToTrust() {
        MicrosoftIdentity identity =
                verifier.verify(token(microsoft, CONSUMERS, claims -> claims.claims(c -> c.remove("email"))), NONCE);

        assertThat(identity.email()).isNull();
        assertThat(identity.emailVerified()).isFalse();
    }

    @Test
    void theIssuerMustNameTheTokensOwnTenant() {
        assertThatThrownBy(() -> verifier.verify(
                        token(
                                microsoft,
                                WORK_TENANT,
                                claims -> claims.issuer("https://login.microsoftonline.com/" + CONSUMERS + "/v2.0")),
                        NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
        assertThatThrownBy(() -> verifier.verify(
                        token(microsoft, WORK_TENANT, claims -> claims.issuer("https://evil.example/v2.0")), NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
    }

    @Test
    void theNonceMustBeTheOneSent() {
        String token = token(microsoft, CONSUMERS, claims -> {});

        assertThatThrownBy(() -> verifier.verify(token, "another")).isInstanceOf(InvalidMicrosoftTokenException.class);
        assertThatThrownBy(() -> verifier.verify(token, null)).isInstanceOf(InvalidMicrosoftTokenException.class);
    }

    @Test
    void tokensForAnotherAppAnotherKeyOrExpiredAreRefused() {
        assertThatThrownBy(() -> verifier.verify(
                        token(microsoft, CONSUMERS, claims -> claims.audience(List.of("another-app"))), NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
        assertThatThrownBy(() -> verifier.verify(token(rsaKeyPair(), CONSUMERS, claims -> {}), NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
        assertThatThrownBy(() -> verifier.verify(
                        token(
                                microsoft,
                                CONSUMERS,
                                claims ->
                                        claims.issuedAt(NOW.minusSeconds(7200)).expiresAt(NOW.minusSeconds(3600))),
                        NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
        assertThatThrownBy(() -> verifier.verify("not.a.jwt", NONCE))
                .isInstanceOf(InvalidMicrosoftTokenException.class);
    }

    @Test
    void withoutAClientIdMicrosoftSignInIsUnavailable() {
        assertThatThrownBy(() -> verifierTrusting(microsoft, "").verify(token(microsoft, CONSUMERS, c -> {}), NONCE))
                .isInstanceOf(MicrosoftSignInUnavailableException.class);
    }

    private static MicrosoftJwksIdTokenVerifier verifierTrusting(KeyPair key, String clientId) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) key.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        return new MicrosoftJwksIdTokenVerifier(clientId, CONSUMERS, decoder, CLOCK);
    }

    private static String token(KeyPair key, String tenant, Consumer<JwtClaimsSet.Builder> adjust) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("https://login.microsoftonline.com/" + tenant + "/v2.0")
                .audience(List.of(CLIENT_ID))
                .subject("pairwise-subject")
                .issuedAt(NOW.minusSeconds(60))
                .notBefore(NOW.minusSeconds(60))
                .expiresAt(NOW.plusSeconds(3540))
                .claim("tid", tenant)
                .claim("oid", "object-1")
                .claim("nonce", NONCE)
                .claim("email", "someone@example.com");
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
