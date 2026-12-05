package app.relentless.appversion;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** The update check's API types (SPEC §4.29). */
public final class AppVersionApi {

    private AppVersionApi() {}

    /** What the server says about a build (FR-UPD-01). */
    public enum AppUpdateStatus {
        /** The latest published, or newer, or the latest isn't known. */
        UP_TO_DATE,
        /** A newer build is published, and this one still works. */
        UPDATE_AVAILABLE,
        /** Older than the minimum: it no longer works with the server. */
        UPDATE_NEEDED
    }

    @Schema(description = "A published build of an app")
    public record AppPublishedBuild(
            @Schema(description = "Its versionCode") long build,

            @Schema(nullable = true, description = "Its versionName, such as 0.1.0") @Nullable
            String version,

            @Schema(nullable = true, description = "The short commit it was built from") @Nullable
            String commit,

            @Schema(nullable = true, description = "When it was built") @Nullable
            Instant builtAt) {

        static AppPublishedBuild of(PublishedBuilds.Published published) {
            return new AppPublishedBuild(
                    published.build(), published.version(), published.commit(), published.builtAt());
        }
    }

    @Schema(description = "Whether an app's build is up to date, can be updated or must be (FR-UPD-01)")
    public record AppUpdateAnswer(
            @Schema(description = "android, wear or ios") String platform,
            @Schema(description = "The build asked about") long build,
            AppUpdateStatus status,

            @Schema(nullable = true, description = "The latest published build, when it's known") @Nullable
            AppPublishedBuild latest,

            @Schema(nullable = true, description = "The oldest build that still works, when there is one") @Nullable
            Long minimumBuild,

            @Schema(nullable = true, description = "Where to download the latest build") @Nullable
            String downloadUrl) {}

    @Schema(
            description =
                    "The update check's answer for the app, and for its watch app when asked (FR-UPD-01, FR-UPD-06)")
    public record AppVersionResponse(
            AppUpdateAnswer app,

            @Schema(nullable = true, description = "The watch app's answer, when its build was given") @Nullable
            AppUpdateAnswer watch) {}

    @Schema(description = "An app's builds, as the admin console shows them (FR-ADM-20)")
    public record AdminAppVersion(
            String platform,

            @Schema(nullable = true, description = "The latest published build, when it's known") @Nullable
            AppPublishedBuild latest,

            @Schema(description = "The minimum in the server's configuration; 0 for none")
            long floorBuild,

            @Schema(nullable = true, description = "The minimum set in the console") @Nullable
            Long setBuild,

            @Schema(nullable = true, description = "When it was set") @Nullable
            Instant setAt,

            @Schema(nullable = true, description = "The minimum in force: the larger of the two") @Nullable
            Long minimumBuild) {}

    @Schema(description = "Every app's builds, for the admin console (FR-ADM-20)")
    public record AdminAppVersionsResponse(java.util.List<AdminAppVersion> apps) {}

    @Schema(description = "A minimum build to set; null clears it (FR-ADM-20)")
    public record AdminAppMinimumRequest(
            @Schema(nullable = true, description = "The oldest build that still works; null for none")
            @Nullable
            @Positive
            @Max(4_000_000_000L)
            Long minimumBuild) {}
}
