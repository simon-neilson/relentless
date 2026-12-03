package app.relentless.auth;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Which ways in there are, on this server and for the signed-in account (D58). */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
class SignInMethodsController {

    private final AuthProperties properties;
    private final AppleTokens appleTokens;
    private final BrowserSignInService browser;
    private final SignInMethodsLookup methods;

    SignInMethodsController(
            AuthProperties properties,
            AppleTokens appleTokens,
            BrowserSignInService browser,
            SignInMethodsLookup methods) {
        this.properties = properties;
        this.appleTokens = appleTokens;
        this.browser = browser;
        this.methods = methods;
    }

    /**
     * @param google Sign in with Google
     * @param apple Sign in with Apple on the iPhone, through its own sheet
     * @param appleInBrowser Sign in with Apple through the browser, for Android and the web
     * @param microsoft Sign in with Microsoft, through the browser
     */
    record SignInProviders(boolean google, boolean apple, boolean appleInBrowser, boolean microsoft) {}

    @GetMapping("/providers")
    @SecurityRequirements
    @Operation(
            summary = "Which ways in this server offers",
            description = "The app and the web show a button only for a provider that's set up.")
    SignInProviders providers() {
        return new SignInProviders(
                !properties.google().clientIds().isEmpty(),
                appleTokens.available(),
                browser.available(BrowserSignInService.Provider.APPLE),
                browser.available(BrowserSignInService.Provider.MICROSOFT));
    }

    @GetMapping("/methods")
    @Operation(summary = "How your account signs in")
    SignInMethodsLookup.SignInMethods methods(CurrentUser user) {
        return methods.of(user.id());
    }
}
