package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The client secret Apple's token endpoints ask for, signed with a key made for the test. */
class AppleTokenClientTest {

    private static final Instant NOW = Instant.parse("2026-12-03T02:00:00Z");

    private final KeyPair key = ecKeyPair();

    @Test
    void theClientSecretIsAShortLivedEs256TokenFromTheTeamForTheApp() throws Exception {
        AppleTokenClient client = client(pem(key, false));

        SignedJWT secret = SignedJWT.parse(client.clientSecret("app.relentless"));

        assertThat(secret.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.ES256);
        assertThat(secret.getHeader().getKeyID()).isEqualTo("KEY123ABCD");
        assertThat(secret.verify(new ECDSAVerifier((ECPublicKey) key.getPublic())))
                .isTrue();
        assertThat(secret.getJWTClaimsSet().getIssuer()).isEqualTo("TEAM123ABC");
        assertThat(secret.getJWTClaimsSet().getSubject()).isEqualTo("app.relentless");
        assertThat(secret.getJWTClaimsSet().getAudience()).containsExactly("https://appleid.apple.com");
        assertThat(secret.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(NOW.plusSeconds(300));
    }

    @Test
    void aKeyWithEscapedNewlinesIsReadToo() {
        assertThat(AppleTokenClient.privateKey(pem(key, true))).isNotNull();
    }

    @Test
    void withoutTheKeyAppleIsUnavailable() {
        AppleTokenClient client = client("");

        assertThat(client.available()).isFalse();
        assertThatThrownBy(() -> client.clientSecret("app.relentless"))
                .isInstanceOf(AppleSignInUnavailableException.class);
    }

    @Test
    void somethingThatIsntAKeyIsRefusedWithoutEchoingIt() {
        assertThatThrownBy(() -> AppleTokenClient.privateKey("not a key"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("not a key");
    }

    private static AppleTokenClient client(String privateKey) {
        AuthProperties.AppleSettings apple = new AuthProperties.AppleSettings(
                List.of("app.relentless"),
                "https://appleid.apple.com",
                "https://appleid.apple.com/auth/keys",
                "https://appleid.apple.com/auth/token",
                "https://appleid.apple.com/auth/revoke",
                "TEAM123ABC",
                "KEY123ABCD",
                privateKey,
                null,
                "https://appleid.apple.com/auth/authorize");
        AuthProperties properties =
                new AuthProperties(null, null, null, null, null, null, null, null, apple, null, null);
        return new AppleTokenClient(properties, JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static String pem(KeyPair key, boolean escapedNewlines) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                .encodeToString(key.getPrivate().getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";
        return escapedNewlines ? pem.replace("\n", "\\n") : pem;
    }

    private static KeyPair ecKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
