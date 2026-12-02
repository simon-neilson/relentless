package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminAccessResponse;
import app.relentless.admin.AdminApi.AdminAiUsageResponse;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin console (SPEC §4.22). Every {@code /api/v1/admin} route is admins only, and 404 to
 * anyone else ({@link AdminGuard}).
 */
@RestController
@Tag(name = "Admin", description = "Use and AI cost across every account, for admins only (SPEC §4.22)")
class AdminController {

    private final AdminAccess access;
    private final AdminAiUsage aiUsage;

    AdminController(AdminAccess access, AdminAiUsage aiUsage) {
        this.access = access;
        this.aiUsage = aiUsage;
    }

    @GetMapping("/api/v1/me/access")
    @Operation(
            operationId = "getAccess",
            summary = "Whether you're an admin",
            description = "Only so the web knows whether to show the admin console's link. The server checks the"
                    + " role on every admin request either way.")
    AdminAccessResponse me(CurrentUser user) {
        return new AdminAccessResponse(access.isAdmin(user.id()));
    }

    @GetMapping("/api/v1/admin/ai")
    @Operation(
            operationId = "getAdminAiUsage",
            summary = "AI use across every account",
            description = "Calls, tokens, cost, latency, escalations and refusals for the period, grouped by agent,"
                    + " model, person or day, and optionally split again. People are labelled, never named"
                    + " (FR-ADM-03). Admins only.")
    AdminAiUsageResponse ai(
            CurrentUser user,
            @Parameter(description = "The first day, in your timezone; 28 days before `to` if left out")
                    @RequestParam(required = false)
                    LocalDate from,
            @Parameter(description = "The last day, in your timezone; today if left out")
                    @RequestParam(required = false)
                    LocalDate to,
            @Parameter(
                            description = "What to group by",
                            schema = @Schema(allowableValues = {"agent", "model", "person", "day"}))
                    @RequestParam(defaultValue = "agent")
                    String by,
            @Parameter(
                            description = "What to split each group by",
                            schema = @Schema(allowableValues = {"agent", "model", "person", "day"}))
                    @RequestParam(required = false)
                    String then) {
        return aiUsage.usage(
                user.id(),
                from,
                to,
                AdminAiUsage.Dimension.parse(by),
                then == null || then.isBlank() ? null : AdminAiUsage.Dimension.parse(then));
    }
}
