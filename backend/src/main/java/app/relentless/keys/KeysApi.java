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

            @Schema(
                    nullable = true,
                    description = "A passkey's credential id, so a device can tell which copy its passkey opens")
            String credentialId,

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

    @Schema(description = "A new device asking to be approved (FR-KEY-05)")
    record StartKeyApprovalRequest(
            @NotBlank @Size(max = 100) @Schema(description = "What this device will be listed as")
            String label,

            @NotBlank @Size(max = 64) @Schema(description = "This device's X25519 public key, 32 bytes, base64url")
            String publicKey) {}

    @Schema(description = "The code to type on a device that's unlocked")
    record KeyApprovalStarted(
            UUID id, @Schema(description = "Six digits") String code, Instant expiresAt) {}

    @Schema(description = "The code a new device shows")
    record ApproveKeyRequest(
            @NotBlank @Size(min = 6, max = 6) String code) {}

    @Schema(description = "Where a request to approve a device stands")
    enum KeyApprovalStatus {
        WAITING,
        APPROVED,
        EXPIRED
    }

    @Schema(description = "A new device's request, as it collects it")
    record KeyApprovalView(
            KeyApprovalStatus status,

            @Schema(
                    nullable = true,
                    description = "Once approved: this device's copy, as its X-Relentless-Key header carries it,"
                            + " sealed to its public key (base64url). Given once.")
            String sealedCopy) {}
}
