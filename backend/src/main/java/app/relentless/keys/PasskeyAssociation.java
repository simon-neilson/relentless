package app.relentless.keys;

import io.swagger.v3.oas.annotations.Hidden;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tells Android that the phone app may use passkeys made for this address (SPEC FR-KEY-03), so a
 * passkey made in the browser opens the app too, and the other way round. Lists the signing keys
 * the app is published with; they're public.
 *
 * <p>It also lets the app open this address's links (Android App Links), such as a manager's code
 * link, {@code /share/{code}}, which opens Sharing with the code (SPEC FR-SHR-02). The app's
 * manifest says which paths it takes; every other link stays in the browser.
 */
// INTEGRATION(passkey-ios): serve apple-app-site-association with the webcredentials app id once the
// iPhone app is built.
@Hidden
@RestController
class PasskeyAssociation {

    static final String PATH = "/.well-known/assetlinks.json";

    private final List<Map<String, Object>> statements;

    PasskeyAssociation(
            @Value("${relentless.privacy.user-keys.android-package:app.relentless}") String androidPackage,
            @Value("${relentless.privacy.user-keys.android-signing-keys:}") List<String> signingKeys) {
        this.statements = List.of(Map.of(
                "relation",
                List.of("delegate_permission/common.get_login_creds", "delegate_permission/common.handle_all_urls"),
                "target",
                Map.of(
                        "namespace",
                        "android_app",
                        "package_name",
                        androidPackage,
                        "sha256_cert_fingerprints",
                        signingKeys.stream().filter(key -> !key.isBlank()).toList())));
    }

    @GetMapping(value = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<List<Map<String, Object>>> assetLinks() {
        return ResponseEntity.ok().cacheControl(CacheControl.noCache()).body(statements);
    }
}
