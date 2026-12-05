package app.relentless.admin;

import app.relentless.admin.AdminApi.AdminAccessResponse;
import app.relentless.admin.AdminApi.AdminAiUsageResponse;
import app.relentless.admin.AdminApi.AdminEngagementResponse;
import app.relentless.admin.AdminApi.AdminFirstRunResponse;
import app.relentless.admin.AdminApi.AdminOverviewResponse;
import app.relentless.admin.AdminApi.AdminPeopleResponse;
import app.relentless.admin.AdminApi.AdminProblemsResponse;
import app.relentless.admin.AdminApi.AdminRetentionResponse;
import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
    private final AdminEngagement engagement;
    private final AdminProblems problems;

    AdminController(AdminAccess access, AdminAiUsage aiUsage, AdminEngagement engagement, AdminProblems problems) {
        this.access = access;
        this.aiUsage = aiUsage;
        this.engagement = engagement;
        this.problems = problems;
    }

    @GetMapping("/api/v1/admin/problems")
    @Operation(
            operationId = "getAdminProblems",
            summary = "Problems and Something's off notes",
            description = "Notes people sent, each with the problems they met in the 10 minutes before, then every"
                    + " problem last seen in the period, newest first: crashes, failed requests, errors shown, logs"
                    + " that failed or went again, things stuck, and requests the server failed. Stripped of"
                    + " health data. Problems older than 90 days are removed. Admins only (FR-ADM-15, FR-ADM-16).")
    AdminProblemsResponse problems(
            CurrentUser user,
            @Parameter(description = "The first day, in your timezone; 28 days before `to` if left out")
                    @RequestParam(required = false)
                    LocalDate from,
            @Parameter(description = "The last day, in your timezone; today if left out")
                    @RequestParam(required = false)
                    LocalDate to) {
        return problems.problems(user.id(), from, to);
    }

    @GetMapping(value = "/api/v1/admin/problems/screenshots/{ref}", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(
            operationId = "getAdminProblemScreenshot",
            summary = "The screenshot sent with a Something's off note",
            description = "A JPEG of the screen the person was on, which they saw and chose to send. It may show"
                    + " health data: each look is audited, it's never cached, and it's erased 30 days after the"
                    + " note. 404 once it's gone. Admins only (FR-ADM-16).")
    ResponseEntity<byte[]> problemScreenshot(CurrentUser user, @PathVariable String ref) {
        return problems.screenshot(user.id(), ref)
                .map(jpeg -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noStore())
                        .body(jpeg))
                .orElseThrow(() -> Problems.notFound("No screenshot by that ref, or it's been erased."));
    }

    @GetMapping("/api/v1/admin/first-run")
    @Operation(
            operationId = "getAdminFirstRun",
            summary = "How new people's first run goes",
            description = "Of the people who joined in the period, how many agreed to the terms, connected a device,"
                    + " set a goal, saw a goal's progress, logged something and came back another day, and the"
                    + " median time to each; and each person's minutes to each step. Admins only (FR-ADM-17).")
    AdminFirstRunResponse firstRun(
            CurrentUser user,
            @Parameter(description = "The first day people joined, in your timezone; 90 days before `to` if left out")
                    @RequestParam(required = false)
                    LocalDate from,
            @Parameter(description = "The last day people joined, in your timezone; today if left out")
                    @RequestParam(required = false)
                    LocalDate to) {
        return problems.firstRun(user.id(), from, to);
    }

    @GetMapping("/api/v1/admin/overview")
    @Operation(
            operationId = "getAdminOverview",
            summary = "The admin console at a glance",
            description = "People and how many are active, stickiness, retention at week 4, AI cost this month and"
                    + " per active person, and each day's active people and AI cost. Admins only (FR-ADM-06).")
    AdminOverviewResponse overview(
            CurrentUser user,
            @Parameter(description = "The first day, in your timezone; 28 days before `to` if left out")
                    @RequestParam(required = false)
                    LocalDate from,
            @Parameter(description = "The last day, in your timezone; today if left out")
                    @RequestParam(required = false)
                    LocalDate to) {
        return engagement.overview(user.id(), from, to);
    }

    @GetMapping("/api/v1/admin/people")
    @Operation(
            operationId = "getAdminPeople",
            summary = "Every account, by label",
            description = "Joined, last active, active days, weeks active, goal checks, clients, and this month's AI"
                    + " against their budget. Never a name, an email or a health figure. Admins only (FR-ADM-07).")
    AdminPeopleResponse people(CurrentUser user) {
        return engagement.people(user.id());
    }

    @GetMapping("/api/v1/admin/engagement")
    @Operation(
            operationId = "getAdminEngagement",
            summary = "Use by function and client",
            description = "For each of the app's functions: people, requests, its share of active days, and the"
                    + " previous period's requests. Admins only (FR-ADM-08).")
    AdminEngagementResponse engagement(
            CurrentUser user,
            @Parameter(description = "The first day, in your timezone; 28 days before `to` if left out")
                    @RequestParam(required = false)
                    LocalDate from,
            @Parameter(description = "The last day, in your timezone; today if left out")
                    @RequestParam(required = false)
                    LocalDate to) {
        return engagement.engagement(user.id(), from, to);
    }

    @GetMapping("/api/v1/admin/retention")
    @Operation(
            operationId = "getAdminRetention",
            summary = "Each person's weeks since joining",
            description = "Active days and whether they checked their goals, week by week from the day they joined, up"
                    + " to 26 weeks. Admins only (FR-ADM-08).")
    AdminRetentionResponse retention(CurrentUser user) {
        return engagement.retention(user.id());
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
            description = "Calls, tokens, cost, latency, escalations and refusals for the period, grouped by function,"
                    + " agent, model, person or day, and optionally split again. People are labelled, never named"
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
                            schema = @Schema(allowableValues = {"function", "agent", "model", "person", "day"}))
                    @RequestParam(defaultValue = "function")
                    String by,
            @Parameter(
                            description = "What to split each group by",
                            schema = @Schema(allowableValues = {"function", "agent", "model", "person", "day"}))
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
