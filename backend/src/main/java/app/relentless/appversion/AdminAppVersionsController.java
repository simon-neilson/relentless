package app.relentless.appversion;

import app.relentless.appversion.AppVersionApi.AdminAppMinimumRequest;
import app.relentless.appversion.AppVersionApi.AdminAppVersionsResponse;
import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * App versions in the admin console (SPEC FR-ADM-20): the latest published builds, and the minimum
 * an admin sets. Admins only, like every {@code /api/v1/admin} route (the admin guard).
 */
@RestController
@Tag(name = "Admin", description = "Use and AI cost across every account, for admins only (SPEC §4.22)")
class AdminAppVersionsController {

    private final AppVersionService versions;

    AdminAppVersionsController(AppVersionService versions) {
        this.versions = versions;
    }

    @GetMapping("/api/v1/admin/app-versions")
    @Operation(
            operationId = "getAdminAppVersions",
            summary = "App versions",
            description = "For each app, the latest published build, the minimum in the server's configuration, the"
                    + " minimum set here and the one in force. Admins only (FR-ADM-20).")
    AdminAppVersionsResponse list() {
        return new AdminAppVersionsResponse(versions.forAdmin());
    }

    @PutMapping("/api/v1/admin/app-versions/{platform}")
    @Operation(
            operationId = "setAdminAppMinimum",
            summary = "Set an app's minimum build",
            description = "Builds older than it are stopped until they're updated; null clears it. One newer than"
                    + " the latest published build is refused. Audited. Admins only (FR-ADM-20).")
    AdminAppVersionsResponse set(
            CurrentUser user, @PathVariable String platform, @Valid @RequestBody AdminAppMinimumRequest request) {
        AppPlatform app = AppPlatform.of(platform).orElseThrow(() -> Problems.notFound("There's no such app."));
        versions.setMinimum(user.id(), app, request.minimumBuild());
        return new AdminAppVersionsResponse(versions.forAdmin());
    }
}
