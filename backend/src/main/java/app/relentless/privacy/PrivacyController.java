package app.relentless.privacy;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.ZoneOffset;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Privacy", description = "Data export and account deletion (FR-DATA-01, FR-DATA-03)")
class PrivacyController {

    private final ExportService exports;
    private final AccountDeletionService deletions;

    PrivacyController(ExportService exports, AccountDeletionService deletions) {
        this.exports = exports;
        this.deletions = deletions;
    }

    @PostMapping("/export")
    @Operation(summary = "Export all of your data as JSON")
    ResponseEntity<ExportBundle> export(CurrentUser user) {
        ExportBundle bundle = exports.export(user.id());
        String filename = "relentless-export-"
                + bundle.exportedAt().atOffset(ZoneOffset.UTC).toLocalDate() + ".json";
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(filename)
                                .build()
                                .toString())
                .body(bundle);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Delete your account and all its data",
            description = "Asks the user to sign in again with Google or Apple, whichever the account has, and"
                    + " sends that fresh ID token (with the nonce, for Apple). An account made before Google"
                    + " sign-in that isn't linked yet sends its password instead. An account with Apple linked"
                    + " has its Apple tokens revoked with Apple (FR-IOS-02).")
    void delete(CurrentUser user, @Valid @RequestBody DeleteAccountRequest request, HttpServletRequest http) {
        deletions.delete(
                user.id(),
                new AccountDeletionService.Confirmation(
                        request.googleIdToken(),
                        request.appleIdentityToken(),
                        request.appleNonce(),
                        request.browserTicket(),
                        request.browserVerifier(),
                        request.password()),
                http.getRemoteAddr());
    }

    /**
     * @param googleIdToken a fresh Google ID token for the account's linked Google account
     * @param appleIdentityToken or a fresh Apple ID token for the account's linked Apple account
     * @param appleNonce the raw nonce the app made for that Apple sign-in
     * @param browserTicket or a ticket from a fresh browser sign-in to the account's linked Microsoft
     *     or Apple account (D58)
     * @param browserVerifier the verifier for that ticket
     * @param password for an account that isn't linked to Google, Apple or Microsoft yet
     */
    record DeleteAccountRequest(
            @Size(max = 4096) String googleIdToken,
            @Size(max = 8192) String appleIdentityToken,
            @Size(max = 256) String appleNonce,
            @Size(max = 8192) String browserTicket,
            @Size(max = 128) String browserVerifier,
            @Size(max = 128) String password) {

        @Override
        public String toString() {
            return "DeleteAccountRequest[***]";
        }
    }
}
