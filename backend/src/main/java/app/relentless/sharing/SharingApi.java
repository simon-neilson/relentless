package app.relentless.sharing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Sharing with a manager (SPEC §4.26). The person's side, under {@code /me/shares}, and the
 * manager's own profile and code. What a manager reads of a person is in {@link PeopleApi}.
 */
public final class SharingApi {

    private SharingApi() {}

    /** Who a manager is, as people see them (FR-SHR-01). */
    public record SharingManager(String displayName, String title) {}

    /** One of the person's session categories, shared or offered (FR-SHR-05). */
    public record SharingCategory(UUID id, String key, String name, String icon) {}

    /**
     * One manager who can see part of the person's record (FR-SHR-04).
     *
     * @param lastViewedAt when the manager last looked; null if they haven't yet
     */
    public record SharingEntry(
            UUID id,
            SharingManager manager,
            List<SharingCategory> categories,
            boolean body,
            Instant since,
            @Schema(nullable = true) Instant lastViewedAt) {}

    /**
     * The person's Sharing (FR-SHR-04).
     *
     * @param categories the person's categories that can be shared, for changing what a manager sees
     * @param available false while sharing can't be offered to this account, with the reason
     */
    public record SharingResponse(
            List<SharingEntry> shares,
            List<SharingCategory> categories,
            boolean available,
            @Schema(nullable = true) String unavailableReason,
            int maxManagers) {}

    /** A code someone was given (FR-SHR-02). */
    public record SharingCodeRequest(
            @NotBlank @Size(max = 64) String code) {}

    /**
     * A category offered when a code is entered, on if the code asked for it (FR-SHR-03).
     *
     * @param asked the code asked for it, so it starts on
     */
    public record SharingChoice(UUID id, String key, String name, String icon, boolean asked) {}

    /**
     * What a code asks for, before anything is shared (FR-SHR-03). Nothing is saved.
     *
     * @param askedNotRecorded the names of categories the code asks for that the person doesn't have
     * @param existingShareId set when the person already shares with this manager
     */
    public record SharingPreview(
            SharingManager manager,
            List<SharingChoice> categories,
            boolean bodyAsked,
            List<String> askedNotRecorded,
            @Schema(nullable = true) UUID existingShareId) {}

    /** Share with the manager whose code this is, these areas only (FR-SHR-03). */
    public record SharingCreateRequest(
            @NotBlank @Size(max = 64) String code,
            @NotNull @Size(max = 50) List<UUID> categoryIds,
            boolean body) {}

    /** Change what a manager sees (FR-SHR-04). */
    public record SharingUpdateRequest(
            @NotNull @Size(max = 50) List<UUID> categoryIds, boolean body) {}

    /** One look a manager took (FR-SHR-04, FR-SHR-07). */
    public record SharingLook(Instant at, String page) {}

    /** A manager's looks over the last 90 days, newest first. */
    public record SharingLooksResponse(List<SharingLook> looks) {}

    /**
     * The signed-in manager's own profile (FR-SHR-01, FR-SHR-11).
     *
     * @param termsVersion the Manager terms' current version, to accept before making a code
     * @param titleSuggestions titles to pick from; any other can be typed
     * @param managerOnly they use Relentless only for the people they look after: no health setup of
     *     their own, and the app opens on People (FR-SHR-01)
     */
    public record ManagerProfileResponse(
            String displayName,
            String title,
            boolean termsAccepted,
            int termsVersion,
            List<String> titleSuggestions,
            boolean managerOnly) {}

    /**
     * "I'm here for the people I look after" (FR-SHR-01): true skips the manager's own health consents
     * and setup and opens on People; false is "Use Relentless for yourself".
     */
    public record ManagerOnlyRequest(boolean managerOnly) {}

    /** Change the name and title people see (FR-SHR-01). */
    public record ManagerProfileUpdate(
            @NotBlank @Size(max = 60) String displayName,
            @NotNull @Size(max = 60) String title) {}

    /** Accept the Manager terms at their current version (FR-SHR-11). */
    public record ManagerTermsRequest(int version) {}
}
