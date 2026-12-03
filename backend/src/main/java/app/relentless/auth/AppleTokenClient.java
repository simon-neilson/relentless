package app.relentless.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Talks to Apple's {@code /auth/token} and {@code /auth/revoke}. Each call signs a short-lived
 * client secret, an ES256 JWT, with the Sign in with Apple key (Apple's "Generate and validate
 * tokens" and "Revoke tokens").
 *
 * <p>Failures are logged without the response or any token, and never stop a sign-in or a deletion.
 */
@Component
class AppleTokenClient implements AppleTokens {

    private static final Logger log = LoggerFactory.getLogger(AppleTokenClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SECRET_LIFETIME = Duration.ofMinutes(5);

    private final AuthProperties.AppleSettings apple;
    private final JsonMapper json;
    private final Clock clock;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    AppleTokenClient(AuthProperties properties, JsonMapper json, Clock clock) {
        this.apple = properties.apple();
        this.json = json;
        this.clock = clock;
    }

    @Override
    public boolean available() {
        return apple.configured();
    }

    @Override
    public Optional<String> refreshToken(String clientId, String authorizationCode, String redirectUri) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret(clientId));
        form.put("code", authorizationCode);
        form.put("grant_type", "authorization_code");
        if (redirectUri != null) {
            form.put("redirect_uri", redirectUri);
        }
        try {
            HttpResponse<String> response = post(apple.tokenUri(), form);
            if (response.statusCode() != 200) {
                log.warn("Apple refused the authorisation code: HTTP {}", response.statusCode());
                return Optional.empty();
            }
            JsonNode body = json.readTree(response.body());
            JsonNode token = body.get("refresh_token");
            return token == null || !token.isString() || token.asString().isBlank()
                    ? Optional.empty()
                    : Optional.of(token.asString());
        } catch (IOException | RuntimeException e) {
            log.warn(
                    "Couldn't swap Apple's authorisation code: {}", e.getClass().getSimpleName());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    @Override
    public boolean revoke(String refreshToken) {
        for (String clientId : apple.audiences()) {
            if (revoke(clientId, refreshToken)) {
                return true;
            }
        }
        return false;
    }

    private boolean revoke(String clientId, String refreshToken) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret(clientId));
        form.put("token", refreshToken);
        form.put("token_type_hint", "refresh_token");
        try {
            HttpResponse<String> response = post(apple.revokeUri(), form);
            if (response.statusCode() != 200) {
                log.warn("Apple refused to revoke a token: HTTP {}", response.statusCode());
                return false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("Couldn't revoke Apple's tokens: {}", e.getClass().getSimpleName());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private HttpResponse<String> post(String uri, Map<String, String> form) throws IOException, InterruptedException {
        String body = form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(uri))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** The client secret Apple asks for: signed by the team's key, for this app, briefly valid. */
    String clientSecret(String clientId) {
        if (!apple.configured()) {
            throw new AppleSignInUnavailableException();
        }
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(apple.teamId().strip())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(SECRET_LIFETIME)))
                .audience(apple.issuer())
                .subject(clientId)
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES256)
                        .keyID(apple.keyId().strip())
                        .build(),
                claims);
        try {
            jwt.sign(new ECDSASigner(privateKey(apple.privateKey())));
        } catch (JOSEException e) {
            throw new IllegalStateException("Can't sign the Sign in with Apple client secret", e);
        }
        return jwt.serialize();
    }

    /** The {@code .p8} file Apple gives: a PKCS #8 EC key in PEM. Escaped newlines are accepted. */
    static ECPrivateKey privateKey(String pem) {
        String base64 = pem.replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        try {
            return (ECPrivateKey) KeyFactory.getInstance("EC")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException | ClassCastException e) {
            throw new IllegalStateException("APPLE_SIWA_KEY isn't a PKCS #8 EC private key", e);
        }
    }
}
