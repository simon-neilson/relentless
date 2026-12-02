package app.relentless.sources;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The connected sources API (SPEC §4.21). */
public final class SourcesApi {

    private SourcesApi() {}

    @Schema(description = "Every source in the registry, with your connection to it where there is one")
    public record SourcesResponse(List<SourceView> sources) {}

    @Schema(description = "A source in the registry (FR-SRC-01)")
    public record SourceView(
            String key,
            String name,

            @Schema(
                    description = "How its records arrive",
                    allowableValues = {"HUB", "API", "PHONE_RECORD", "FILE", "SHARED_PAGE", "TIMER"})
            String route,

            @Schema(description = "SESSIONS, TOTALS or both")
            List<String> records,

            @Schema(description = "Whether the coach may see what it brings in")
            boolean coachSees,

            @Schema(description = "Where it can be connected: android, ios, web. Empty for everywhere.")
            List<String> platforms,

            @Schema(description = "What is read, shown before anything is asked for (FR-SRC-02)")
            String reads,

            @Schema(description = "Why it's read") String why,

            @Schema(description = "Whether connecting it means choosing which of your session types its labels become")
            boolean mapped,

            @Schema(nullable = true, description = "When its terms were last read for this use (FR-SRC-05)")
            LocalDate termsReadOn,

            @Schema(nullable = true, description = "What its terms allow")
            String termsAllow,

            @Schema(nullable = true, description = "Your connection, or null when it isn't connected")
            SourceConnectionView connection) {}

    @Schema(description = "Your connection to a source (FR-SRC-02)")
    public record SourceConnectionView(
            @Schema(allowableValues = {"CONNECTED", "FAILING"})
            String status,

            List<SourceMappingItem> mapping,
            Instant connectedAt,
            @Schema(nullable = true) Instant lastSyncedAt,
            @Schema(nullable = true) String lastError) {}

    @Schema(description = "One of a source's labels, such as an app, and the session type its records become")
    public record SourceMappingItem(
            @NotBlank @Size(max = 200) @Schema(description = "The source's own id for it")
            String label,

            @NotBlank @Size(max = 80) @Schema(description = "What it's called, for showing")
            String name,

            @NotNull UUID sessionTypeId) {}

    @Schema(description = "Which of your session types each label becomes. A label that isn't here is never read.")
    public record ConnectSourceRequest(
            @NotNull @Size(max = 50) List<@Valid SourceMappingItem> mapping) {}

    @Schema(description = "Records a source on this phone kept, such as an app's time open, for the labels you mapped")
    public record SourceRecordsRequest(
            @NotNull @Size(max = 500) List<@Valid SourceRecordInput> records) {}

    @Schema(description = "One session the source recorded: when it started and ended")
    public record SourceRecordInput(
            @NotBlank @Size(max = 200) @Schema(description = "The source's own id for it, so a resend changes nothing")
            String externalId,

            @NotBlank @Size(max = 200) @Schema(description = "The label it belongs to, as in your mapping")
            String label,

            @NotNull Instant startAt,
            @NotNull Instant endAt) {}

    @Schema(description = "What came of the records")
    public record SourceRecordsResponse(
            int created,
            int updated,
            int unchanged,

            @Schema(description = "Joined a session logged in Train, adding no second one")
            int joined,

            @Schema(description = "Not mapped, too short, or for a type that's gone: never guessed at")
            int skipped) {}

    @Schema(description = "What disconnecting did")
    public record DisconnectSourceResponse(
            @Schema(description = "Whether what the source brought in was deleted")
            boolean deleted) {}
}
