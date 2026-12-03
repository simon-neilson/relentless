package app.relentless.keys;

import app.relentless.common.crypto.KeyCopyKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Your key's API types (SPEC §4.23, §8.5). */
final class KeysApi {

    private KeysApi() {}

    @Schema(description = "Who can unlock the account's data (FR-KEY-02)")
    enum KeyCustody {
        STANDARD,
        PRIVATE
    }

    @Schema(description = "One copy of the account's key (FR-KEY-03)")
    record KeyCopyView(
            UUID id,
            KeyCopyKind kind,

            @Schema(nullable = true, description = "The device's or passkey's name")
            String label,

            Instant createdAt,
            @Schema(nullable = true) Instant lastUsedAt) {}

    @Schema(description = "The account's key: its custody and copies")
    record KeyStatusResponse(
            KeyCustody custody,

            @Schema(description = "Whether Private can be chosen yet (FR-KEY-14)")
            boolean privateOffered,

            List<KeyCopyView> copies) {}

    @Schema(description = "A device's or a passkey's copy to add")
    record AddKeyCopyRequest(
            @NotNull @Schema(allowableValues = {"DEVICE", "PASSKEY"})
            KeyCopyKind kind,

            @NotBlank @Size(max = 100) String label,

            @NotBlank
            @Size(max = 200)
            @Schema(
                    description =
                            "The copy's secret, base64url: a device's random 32 bytes or the passkey's" + " PRF output")
            String secret,

            @Size(max = 1024) @Schema(nullable = true, description = "A passkey's credential id")
            String credentialId) {}

    @Schema(description = "A new recovery code, shown once")
    record RecoveryCodeResponse(
            @Schema(
                    description = "32 letters and digits in groups of 4. Its secret is the letters and digits alone,"
                            + " upper case")
            String code) {}
}
