package app.relentless.ownai;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/ai/own} (SPEC §4.24). */
public final class OwnAiApi {

    private OwnAiApi() {}

    /** What happens to a request the person's model can't handle (FR-OWN-04). */
    public enum WhenUnable {
        /** It runs on Relentless's AI, under the person's monthly budget. */
        RELENTLESS,
        /** It doesn't run, and the feature says why. */
        OFF
    }

    /** A connection's three models, one per tier (FR-OWN-02). */
    @Schema(name = "OwnAiModels")
    public record Models(
            @NotBlank @Size(max = 200) String quick,
            @NotBlank @Size(max = 200) String everyday,
            @NotBlank @Size(max = 200) String strongest) {}

    /**
     * A provider a person can connect (FR-OWN-01).
     *
     * @param family what its models are called, such as GPT or Grok
     * @param needsAddress the person gives the server's address (self-hosted and other)
     * @param keyRequired a key is needed; otherwise it's optional
     * @param keyUrl where to make a key, if anywhere
     * @param documents it reads PDFs, for context extraction (FR-OWN-04)
     * @param suggested the models filled in for each tier; empty strings when there are none
     */
    @Schema(name = "OwnAiProvider")
    public record ProviderView(
            String id,
            String label,
            String family,
            boolean needsAddress,
            boolean keyRequired,
            @Schema(nullable = true) String keyUrl,
            boolean documents,
            Models suggested) {}

    /**
     * The person's connection. Never the key: only its last four characters (FR-OWN-06).
     *
     * @param baseUrl the server's address, for self-hosted and other; null otherwise
     * @param keyLast4 null when no key was given
     * @param checks what each tier's model showed it can do (FR-OWN-03); null if never checked
     * @param checkedAt when the models' abilities were last checked; null if never
     * @param lastOkAt the last call that worked
     * @param lastFailure why the last call failed, as a reason code (FR-OWN-05)
     */
    @Schema(name = "OwnAiConnection")
    public record ConnectionView(
            String provider,
            String providerLabel,
            @Schema(nullable = true) String baseUrl,
            @Schema(nullable = true) String keyLast4,
            Models models,
            WhenUnable whenUnable,
            @Schema(nullable = true) Checks checks,
            @Schema(nullable = true) Instant checkedAt,
            @Schema(nullable = true) Instant lastOkAt,
            @Schema(nullable = true) OwnAiException.Reason lastFailure,
            @Schema(nullable = true) Instant lastFailureAt) {}

    /**
     * What one model showed it can do (FR-OWN-03).
     *
     * @param tools "Uses your data": it called the test tool correctly and read its answer
     * @param images "Reads photos"
     * @param structured "Structured answers": it held an answer to a JSON schema
     */
    @Schema(name = "OwnAiModelAbilities")
    public record ModelAbilities(String model, boolean answers, boolean tools, boolean images, boolean structured) {}

    /** Each tier's model's abilities. */
    @Schema(name = "OwnAiChecks")
    public record Checks(ModelAbilities quick, ModelAbilities everyday, ModelAbilities strongest) {}

    /**
     * Lists a provider's models for the pickers (FR-OWN-02).
     *
     * @param apiKey null uses the saved key, when the provider is the same
     */
    @Schema(name = "OwnAiModelsRequest")
    public record ModelsRequest(
            @NotBlank @Size(max = 40) String provider,
            @Schema(nullable = true) @Size(max = 500) String baseUrl,
            @Schema(nullable = true) @Size(max = 1000) String apiKey) {}

    @Schema(name = "OwnAiModelList")
    public record ModelList(List<String> models) {}

    /**
     * @param enabled the feature is on here (FR-OWN-11); when it isn't, nothing else is filled in
     * @param consentVersion the version of the {@code OWN_AI} consent to send when connecting (FR-OWN-08)
     * @param connection null while Relentless's AI runs everything
     */
    @Schema(name = "OwnAiStatus")
    public record Status(
            boolean enabled,
            int consentVersion,
            List<ProviderView> providers,
            @Schema(nullable = true) ConnectionView connection) {}

    /**
     * Connects the person's own AI, or changes it.
     *
     * @param baseUrl required for self-hosted and other; ignored otherwise
     * @param apiKey null keeps the saved key, when the provider hasn't changed
     * @param consentVersion the {@code OWN_AI} consent version the person agreed to, naming this provider
     * @param attemptId made up by the app for this attempt, so Cancel can stop it while its check runs
     */
    @Schema(name = "OwnAiConnectRequest")
    public record ConnectRequest(
            @NotBlank @Size(max = 40) String provider,
            @Schema(nullable = true) @Size(max = 500) String baseUrl,
            @Schema(nullable = true) @Size(max = 1000) String apiKey,
            @NotNull @Valid Models models,
            @NotNull WhenUnable whenUnable,
            @NotNull @Positive Integer consentVersion,
            @Schema(nullable = true) UUID attemptId) {}
}
