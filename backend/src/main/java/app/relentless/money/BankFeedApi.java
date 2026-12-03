package app.relentless.money;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Bank feeds through the API (FR-MON-17). */
public final class BankFeedApi {

    private BankFeedApi() {}

    @Schema(description = "Bank feeds: whether this person can connect one, and the ones they have")
    public record BankFeedsResponse(
            @Schema(description = "Whether connecting a bank is offered to this person now")
            boolean available,

            List<BankFeedView> feeds) {}

    @Schema(description = "A connection to a bank feed")
    public record BankFeedView(
            UUID id,

            @Schema(
                    description = "ACTIVE, EXPIRING (consent ends within 14 days), ENDED or FAILED",
                    allowableValues = {"ACTIVE", "EXPIRING", "ENDED", "FAILED"})
            String status,

            @Schema(description = "The last day the consent lasts to", nullable = true) @Nullable
            LocalDate consentEndsOn,

            @Schema(description = "When records were last fetched", nullable = true) @Nullable
            Instant lastSyncedAt,

            List<BankFeedAccountView> accounts) {}

    @Schema(description = "A money account a feed fills")
    public record BankFeedAccountView(UUID accountId, String name) {}

    @Schema(description = "Where to send the person to consent at the provider")
    public record BankFeedConnectView(UUID id, String url) {}

    @Schema(description = "What the provider sent back after consent")
    public record BankFeedCompleteRequest(
            @NotBlank @Size(max = 200) String state,
            @NotBlank @Size(max = 2000) String code) {}
}
