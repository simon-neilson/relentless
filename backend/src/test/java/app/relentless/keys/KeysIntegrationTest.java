package app.relentless.keys;

import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.crypto.ApprovalSeal;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.XECPrivateKey;
import java.security.interfaces.XECPublicKey;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Your key (SPEC §4.23): copies, custody and unlocking a request with a copy's secret. */
@TestPropertySource(properties = "relentless.privacy.user-keys.private-offered=true")
class KeysIntegrationTest extends IntegrationTest {

    private static final String KEY = "/api/v1/me/key";
    private static final String SECTIONS = "/api/v1/context/sections";
    private static final String NOTE = "Made-up note: knee surgery years ago, cleared for all training.";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Test
    void aNewAccountIsStandardWithRelentlesssCopyOnly() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);

        JsonNode status = api.body(api.get(KEY, user.accessToken()));

        assertThat(status.get("custody").stringValue()).isEqualTo("STANDARD");
        assertThat(kinds(status)).containsExactly("KMS");
    }

    @Test
    void privateNeedsARecoveryCodeAndAHeldCopyFirst() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);

        assertThat(api.post(KEY + "/private", user.accessToken(), null)).hasStatus(HttpStatus.CONFLICT);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        assertThat(api.post(KEY + "/private", user.accessToken(), null)).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aPrivateAccountsDataOpensOnlyWithOneOfItsCopies() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        byte[] device = secret();
        UUID deviceCopy = addDeviceCopy(user, device);
        String code = api.body(api.post(KEY + "/recovery-code", user.accessToken(), null))
                .get("code")
                .stringValue();
        assertThat(code).matches("([A-Z2-7]{4}-){7}[A-Z2-7]{4}");

        JsonNode status = api.body(api.post(KEY + "/private", user.accessToken(), null));

        assertThat(status.get("custody").stringValue()).isEqualTo("PRIVATE");
        assertThat(kinds(status)).containsExactlyInAnyOrder("DEVICE", "RECOVERY");
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.data_key_copy where user_id = ? and kind = 'KMS'",
                                Integer.class,
                                user.id()))
                .isZero();

        // Locked without a copy, or with the wrong secret.
        assertThat(readHealthNote(user, null)).hasStatus(HttpStatus.LOCKED);
        assertThat(readHealthNote(user, header(deviceCopy, secret()))).hasStatus(HttpStatus.LOCKED);
        assertThat(api.body(readHealthNote(user, null)).get("type").stringValue())
                .endsWith("/key-locked");

        // Open with this device's copy, or with the recovery code.
        assertThat(note(readHealthNote(user, header(deviceCopy, device)))).isEqualTo(NOTE);
        UUID recoveryCopy = copyOfKind(user, deviceCopy, device, "RECOVERY");
        byte[] codeSecret = code.replace("-", "").getBytes(StandardCharsets.US_ASCII);
        assertThat(note(readHealthNote(user, header(recoveryCopy, codeSecret)))).isEqualTo(NOTE);

        // A copy of one account never opens another's.
        TestUser other = consentedUser(api);
        writeHealthNote(other, null);
        addDeviceCopy(other, secret());
        api.post(KEY + "/recovery-code", other.accessToken(), null);
        assertThat(api.post(KEY + "/private", other.accessToken(), null)).hasStatusOk();
        assertThat(readHealthNote(other, header(recoveryCopy, codeSecret))).hasStatus(HttpStatus.LOCKED);
    }

    @Test
    void aPasskeysCopyIsListedByItsCredentialAndOpensFromAnySession() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        byte[] prf = secret();
        MvcTestResult added = api.post(
                KEY + "/copies",
                user.accessToken(),
                Map.of(
                        "kind",
                        "PASSKEY",
                        "label",
                        "Passkey",
                        "secret",
                        encode(prf),
                        "credentialId",
                        "bWFkZS11cC1jcmVkZW50aWFs"));
        assertThat(added).hasStatus(HttpStatus.CREATED);
        UUID passkeyCopy = UUID.fromString(api.body(added).get("id").stringValue());
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        assertThat(api.post(KEY + "/private", user.accessToken(), null)).hasStatusOk();

        JsonNode passkey = api.body(api.get(KEY, user.accessToken()))
                .get("copies")
                .valueStream()
                .filter(c -> c.get("kind").stringValue().equals("PASSKEY"))
                .findFirst()
                .orElseThrow();
        assertThat(passkey.get("credentialId").stringValue()).isEqualTo("bWFkZS11cC1jcmVkZW50aWFs");

        // A passkey isn't tied to a session: it opens on a device signed in afterwards.
        TestUser elsewhere = signInAgain(user);
        assertThat(note(readHealthNote(elsewhere, header(passkeyCopy, prf)))).isEqualTo(NOTE);
    }

    @Test
    void aDevicesCopyOpensOnlyForItsSessionAndGoesWhenItSignsOut() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        byte[] device = secret();
        UUID deviceCopy = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        api.post(KEY + "/private", user.accessToken(), null);

        // Signed in again elsewhere: a new session, which this device's copy doesn't open.
        TestUser elsewhere = signInAgain(user);
        assertThat(readHealthNote(elsewhere, header(deviceCopy, device))).hasStatus(HttpStatus.LOCKED);

        assertThat(api.logout(user.refreshToken())).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.data_key_copy where id = ?", Integer.class, deviceCopy))
                .isZero();
    }

    @Test
    void aNewDeviceIsApprovedFromAnUnlockedOneAndOnlyItCanOpenItsCopy() throws Exception {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        byte[] device = secret();
        UUID deviceCopy = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        api.post(KEY + "/private", user.accessToken(), null);
        TestUser newPhone = signInAgain(user);
        assertThat(readHealthNote(newPhone, null)).hasStatus(HttpStatus.LOCKED);

        // The new phone makes a key pair and asks, while locked.
        KeyPair pair = KeyPairGenerator.getInstance("X25519").generateKeyPair();
        byte[] publicKey = ApprovalSeal.raw((XECPublicKey) pair.getPublic());
        JsonNode started = api.body(api.post(
                KEY + "/approvals",
                newPhone.accessToken(),
                Map.of("label", "A made-up phone", "publicKey", encode(publicKey))));
        String code = started.get("code").stringValue();
        assertThat(code).matches("\\d{6}");
        String approval = KEY + "/approvals/" + started.get("id").stringValue();
        assertThat(api.body(api.get(approval, newPhone.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("WAITING");

        // Only an unlocked device approves, and only with the code shown.
        assertThat(send(HttpMethod.POST, KEY + "/approvals/approve", user, null, Map.of("code", code)))
                .hasStatus(HttpStatus.LOCKED);
        String wrong = code.equals("000000") ? "000001" : "000000";
        assertThat(send(
                        HttpMethod.POST,
                        KEY + "/approvals/approve",
                        user,
                        header(deviceCopy, device),
                        Map.of("code", wrong)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(
                        HttpMethod.POST,
                        KEY + "/approvals/approve",
                        user,
                        header(deviceCopy, device),
                        Map.of("code", code)))
                .hasStatus(HttpStatus.NO_CONTENT);

        // Collected once, opened only with the new phone's private key, and it unlocks that phone.
        JsonNode approved = api.body(api.get(approval, newPhone.accessToken()));
        assertThat(approved.get("status").stringValue()).isEqualTo("APPROVED");
        byte[] privateKey = ((XECPrivateKey) pair.getPrivate()).getScalar().orElseThrow();
        String newHeader = new String(
                ApprovalSeal.open(
                        privateKey,
                        publicKey,
                        Base64.getUrlDecoder().decode(approved.get("sealedCopy").stringValue())),
                StandardCharsets.US_ASCII);
        assertThat(note(readHealthNote(newPhone, newHeader))).isEqualTo(NOTE);
        assertThat(readHealthNote(user, newHeader)).hasStatus(HttpStatus.LOCKED);
        assertThat(api.body(api.get(approval, newPhone.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("EXPIRED");
        assertThat(kinds(api.body(send(HttpMethod.GET, KEY, newPhone, newHeader, null))))
                .containsExactlyInAnyOrder("DEVICE", "DEVICE", "RECOVERY");

        // Five wrong codes void a waiting request.
        String again = KEY + "/approvals/"
                + api.body(api.post(
                                KEY + "/approvals",
                                newPhone.accessToken(),
                                Map.of("label", "A made-up phone", "publicKey", encode(publicKey))))
                        .get("id")
                        .stringValue();
        for (int i = 0; i < KeysService.WRONG_CODES; i++) {
            send(
                    HttpMethod.POST,
                    KEY + "/approvals/approve",
                    user,
                    header(deviceCopy, device),
                    Map.of("code", "12345a"));
        }
        assertThat(api.body(api.get(again, newPhone.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("EXPIRED");
    }

    @Test
    void goingBackToStandardNeedsAnUnlockedRequest() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        byte[] device = secret();
        UUID deviceCopy = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        api.post(KEY + "/private", user.accessToken(), null);

        assertThat(send(HttpMethod.POST, KEY + "/standard", user, null, null)).hasStatus(HttpStatus.LOCKED);
        MvcTestResult back = send(HttpMethod.POST, KEY + "/standard", user, header(deviceCopy, device), null);

        assertThat(back).hasStatusOk();
        assertThat(api.body(back).get("custody").stringValue()).isEqualTo("STANDARD");
        assertThat(note(readHealthNote(user, null))).isEqualTo(NOTE);
    }

    @Test
    void aPrivateAccountKeepsAtLeastOneCopyAndRelentlesssCopyCantBeRemoved() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);
        JsonNode kms = api.body(api.get(KEY, user.accessToken())).get("copies").get(0);
        assertThat(api.delete(KEY + "/copies/" + kms.get("id").stringValue(), user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);

        byte[] device = secret();
        UUID deviceCopy = addDeviceCopy(user, device);
        api.post(KEY + "/recovery-code", user.accessToken(), null);
        api.post(KEY + "/private", user.accessToken(), null);
        UUID recovery = copyOfKind(user, deviceCopy, device, "RECOVERY");

        assertThat(api.delete(KEY + "/copies/" + recovery, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.delete(KEY + "/copies/" + deviceCopy, user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void androidIsToldWhichAppMayUseThisAddresssPasskeys() {
        MvcTestResult result = api.get("/.well-known/assetlinks.json", null);

        assertThat(result).hasStatusOk();
        JsonNode statement = api.body(result).get(0);
        assertThat(statement.get("relation").get(0).stringValue())
                .isEqualTo("delegate_permission/common.get_login_creds");
        // And the app may open its links, such as a manager's code link (FR-SHR-02).
        assertThat(statement.get("relation").get(1).stringValue())
                .isEqualTo("delegate_permission/common.handle_all_urls");
        assertThat(statement.get("target").get("package_name").stringValue()).isEqualTo("app.relentless");
        assertThat(statement
                        .get("target")
                        .get("sha256_cert_fingerprints")
                        .get(0)
                        .stringValue())
                .matches("([0-9A-F]{2}:){31}[0-9A-F]{2}");
    }

    @Test
    void aMalformedKeyHeaderIsRefused() {
        TestUser user = consentedUser(api);

        assertThat(readHealthNote(user, "not-a-key")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void deletingTheAccountErasesItsKeyFirst() {
        TestUser user = consentedUser(api);
        writeHealthNote(user, null);

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", googleToken(user))))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.data_key_copy where user_id = ?", Integer.class, user.id()))
                .isZero();
    }

    private UUID addDeviceCopy(TestUser user, byte[] secret) {
        MvcTestResult added = api.post(
                KEY + "/copies",
                user.accessToken(),
                Map.of("kind", "DEVICE", "label", "Test phone", "secret", encode(secret)));
        assertThat(added).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(api.body(added).get("id").stringValue());
    }

    private UUID copyOfKind(TestUser user, UUID unlockCopy, byte[] secret, String kind) {
        JsonNode status = api.body(send(HttpMethod.GET, KEY, user, header(unlockCopy, secret), null));
        for (JsonNode copy : status.get("copies")) {
            if (copy.get("kind").stringValue().equals(kind)) {
                return UUID.fromString(copy.get("id").stringValue());
            }
        }
        throw new AssertionError("No " + kind + " copy");
    }

    private void writeHealthNote(TestUser user, String key) {
        JsonNode section = healthSection(user, key);
        Map<String, Object> body = new HashMap<>();
        body.put("bodyMd", NOTE);
        body.put("expectedVersion", section.get("version").intValue());
        assertThat(send(HttpMethod.PATCH, SECTIONS + "/" + section.get("id").stringValue(), user, key, body))
                .hasStatusOk();
    }

    private MvcTestResult readHealthNote(TestUser user, String key) {
        return send(HttpMethod.GET, SECTIONS, user, key, null);
    }

    private JsonNode healthSection(TestUser user, String key) {
        for (JsonNode section : api.body(readHealthNote(user, key)).get("sections")) {
            if (section.get("type").stringValue().equals("health_medical")) {
                return section;
            }
        }
        throw new AssertionError("No health section");
    }

    private String note(MvcTestResult sections) {
        for (JsonNode section : api.body(sections).get("sections")) {
            if (section.get("type").stringValue().equals("health_medical")) {
                return section.get("bodyMd").stringValue();
            }
        }
        throw new AssertionError("No health section");
    }

    private TestUser signInAgain(TestUser user) {
        MvcTestResult result = api.signInWithGoogle(googleToken(user), null);
        assertThat(result).hasStatusOk();
        return TestUser.from(user.email(), user.googleSubject(), api.body(result));
    }

    private MvcTestResult send(HttpMethod method, String path, TestUser user, String key, Object body) {
        var request = mvc.method(method).uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
        if (key != null) {
            request.header("X-Relentless-Key", key);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return request.exchange();
    }

    private static List<String> kinds(JsonNode status) {
        return status.get("copies")
                .valueStream()
                .map(c -> c.get("kind").stringValue())
                .toList();
    }

    private static String header(UUID copy, byte[] secret) {
        return copy + "." + encode(secret);
    }

    private static byte[] secret() {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        return secret;
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String googleToken(TestUser user) {
        return app.relentless.support.TestApi.googleToken(user);
    }
}
