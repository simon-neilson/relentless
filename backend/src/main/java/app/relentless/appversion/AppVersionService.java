package app.relentless.appversion;

import app.relentless.appversion.AppVersionApi.AdminAppVersion;
import app.relentless.appversion.AppVersionApi.AppPublishedBuild;
import app.relentless.appversion.AppVersionApi.AppUpdateAnswer;
import app.relentless.appversion.AppVersionApi.AppUpdateStatus;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Says whether a build is up to date, can be updated or must be (SPEC §4.29, D79). */
@Service
public class AppVersionService {

    private final AppVersionProperties properties;
    private final PublishedBuilds published;
    private final AppMinimums minimums;
    private final AuditService audit;
    private final RowLevelSecurity rowLevelSecurity;

    AppVersionService(
            AppVersionProperties properties,
            PublishedBuilds published,
            AppMinimums minimums,
            AuditService audit,
            RowLevelSecurity rowLevelSecurity) {
        this.properties = properties;
        this.published = published;
        this.minimums = minimums;
        this.audit = audit;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** The answer for a build (FR-UPD-01). */
    public AppUpdateAnswer answer(AppPlatform platform, long build) {
        Optional<PublishedBuilds.Published> latest = published.latest(platform);
        @Nullable Long minimum = minimum(platform);
        AppUpdateStatus status;
        if (minimum != null && build < minimum) {
            status = AppUpdateStatus.UPDATE_NEEDED;
        } else if (latest.isPresent() && build < latest.get().build()) {
            status = AppUpdateStatus.UPDATE_AVAILABLE;
        } else {
            status = AppUpdateStatus.UP_TO_DATE;
        }
        URI download = properties.download(platform);
        return new AppUpdateAnswer(
                platform.id(),
                build,
                status,
                latest.map(AppPublishedBuild::of).orElse(null),
                minimum,
                download == null ? null : download.toString());
    }

    /** Every app's builds, for the console (FR-ADM-20). */
    public List<AdminAppVersion> forAdmin() {
        var set = minimums.all();
        return Arrays.stream(AppPlatform.values())
                .map(platform -> {
                    AppMinimums.Set mine = set.get(platform);
                    return new AdminAppVersion(
                            platform.id(),
                            published
                                    .latest(platform)
                                    .map(AppPublishedBuild::of)
                                    .orElse(null),
                            properties.floor(platform),
                            mine == null ? null : mine.build(),
                            mine == null ? null : mine.setAt(),
                            minimum(platform));
                })
                .toList();
    }

    /**
     * Sets the console's minimum for a platform, or clears it (FR-ADM-20). One above the latest
     * published build is refused, so nobody is stopped with nothing to update to.
     */
    @Transactional
    public void setMinimum(UUID adminId, AppPlatform platform, @Nullable Long build) {
        if (build != null) {
            long latest = published
                    .latest(platform)
                    .map(PublishedBuilds.Published::build)
                    .orElseThrow(() -> Problems.conflict(
                            "The latest build of this app isn't known, so a minimum can't be set yet.",
                            "latest_unknown"));
            if (build > latest) {
                throw Problems.conflict(
                        "That build is newer than the latest published one, so nobody could update to it.",
                        "above_latest");
            }
        }
        rowLevelSecurity.bindUser(adminId);
        audit.record(
                adminId, AuditActor.ADMIN, AuditAction.ADMIN_CHANGED_APP_MINIMUM, "app_minimum_build", platform.id());
        minimums.set(platform, build, adminId);
    }

    /** The larger of the configuration's floor and the console's minimum, or null when neither is set. */
    private @Nullable Long minimum(AppPlatform platform) {
        long floor = properties.floor(platform);
        AppMinimums.Set set = minimums.all().get(platform);
        long minimum = Math.max(floor, set == null ? 0 : set.build());
        return minimum > 0 ? minimum : null;
    }
}
