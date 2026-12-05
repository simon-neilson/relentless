package app.relentless.appversion;

import app.relentless.appversion.AppVersionApi.AppVersionResponse;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The update check (SPEC §4.29). Needs no sign-in, so the sign-in screen can be stopped too. */
@RestController
@Tag(name = "App versions", description = "Whether an app's build is up to date (SPEC §4.29)")
class AppVersionController {

    private final AppVersionService versions;

    AppVersionController(AppVersionService versions) {
        this.versions = versions;
    }

    @GetMapping("/api/v1/app/version")
    @SecurityRequirements
    @Operation(
            operationId = "getAppVersion",
            summary = "Whether this build is up to date",
            description = "Up to date, update available or update needed, with the latest published build, the"
                    + " minimum and where to download it. With watchBuild, the watch app's answer too. Needs no"
                    + " sign-in (FR-UPD-01, FR-UPD-06).")
    AppVersionResponse version(
            @Parameter(description = "android or ios") @RequestParam String platform,
            @Parameter(description = "The app's build number (versionCode)") @RequestParam long build,
            @Parameter(description = "The watch app's build number, when one is on a watch")
                    @RequestParam(required = false)
                    @Nullable
                    Long watchBuild) {
        AppPlatform app = AppPlatform.of(platform)
                .filter(p -> p != AppPlatform.WEAR)
                .orElseThrow(() -> Problems.badRequest("platform must be android or ios."));
        if (build < 0 || (watchBuild != null && watchBuild < 0)) {
            throw Problems.badRequest("A build number can't be negative.");
        }
        return new AppVersionResponse(
                versions.answer(app, build), watchBuild == null ? null : versions.answer(AppPlatform.WEAR, watchBuild));
    }
}
