package app.relentless.demo;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Looking after the demo profiles from the admin console (SPEC FR-ACC-12, FR-ADM-14): Save as,
 * Reset, Delete and renaming. Admins only, like every {@code /api/v1/admin} route ({@code
 * AdminGuard}): the demos are open to anyone, so changing which exist is kept to admins.
 */
@RestController
@Tag(name = "Admin", description = "Use and AI cost across every account, for admins only (SPEC §4.22)")
class AdminDemoController {

    private final DemoService demos;
    private final Personas personas;

    AdminDemoController(DemoService demos, Personas personas) {
        this.demos = demos;
        this.personas = personas;
    }

    /**
     * A demo profile, for the admin console.
     *
     * @param builtIn made from a persona file, so Reset builds it again from the file
     * @param opened whether anyone has opened it yet; it's built the first time
     * @param fedUntil when its simulated sources last sent data; they fill in the time since when
     *     it's next used
     * @param fedBy the name of the made-up person whose sources feed it, or null for none
     */
    record AdminDemoProfile(
            UUID id,
            String name,
            String summary,
            boolean builtIn,
            boolean opened,
            @Schema(nullable = true) Instant fedUntil,
            @Schema(nullable = true) String fedBy,
            Instant createdAt) {

        static AdminDemoProfile of(DemoService.DemoProfile p, Personas personas) {
            DemoService.Account live = p.live();
            String feed = p.feed();
            return new AdminDemoProfile(
                    p.id(),
                    p.name(),
                    p.summary(),
                    p.persona() != null,
                    live != null,
                    live == null ? null : live.fedUntil(),
                    feed == null ? null : personas.get(feed).map(Persona::name).orElse(null),
                    p.createdAt());
        }
    }

    /** @param enabled false when this server offers no demo accounts */
    record AdminDemoProfilesResponse(boolean enabled, List<AdminDemoProfile> profiles) {}

    /**
     * @param name what the chooser calls it, such as "Ava, 38, after a month"
     * @param summary its line in the chooser
     */
    record AdminDemoProfileRequest(
            @NotBlank @Size(max = 60) String name,
            @Size(max = 200) String summary) {}

    @GetMapping("/api/v1/admin/demo-profiles")
    @Operation(
            operationId = "getAdminDemoProfiles",
            summary = "The demo profiles",
            description = "Every demo profile the sign-in screen offers, in its order. Admins only (FR-ADM-14).")
    AdminDemoProfilesResponse list() {
        return new AdminDemoProfilesResponse(
                demos.enabled(),
                demos.profiles().stream()
                        .map(p -> AdminDemoProfile.of(p, personas))
                        .toList());
    }

    @PostMapping("/api/v1/admin/demo-profiles/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "saveAdminDemoProfileAs",
            summary = "Save a demo profile as a new one",
            description = "Copies the profile as it is now, with everything changed in it, into a new profile with"
                    + " its own shared account. Reset puts the new one back to this copy. Admins only (FR-ADM-14).")
    AdminDemoProfile saveAs(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody AdminDemoProfileRequest request) {
        return AdminDemoProfile.of(demos.saveAs(user.id(), id, request.name(), request.summary()), personas);
    }

    @PostMapping("/api/v1/admin/demo-profiles/{id}/reset")
    @Operation(
            operationId = "resetAdminDemoProfile",
            summary = "Reset a demo profile",
            description = "Puts the profile back as it was saved: a built-in one is built again from its made-up"
                    + " person, a copy goes back to how it was when saved. Anyone signed in to it stays signed in."
                    + " Admins only (FR-ADM-14).")
    AdminDemoProfile reset(CurrentUser user, @PathVariable UUID id) {
        return AdminDemoProfile.of(demos.reset(user.id(), id), personas);
    }

    @PatchMapping("/api/v1/admin/demo-profiles/{id}")
    @Operation(
            operationId = "describeAdminDemoProfile",
            summary = "Rename a demo profile",
            description = "Changes its name and line in the chooser. Admins only (FR-ADM-14).")
    AdminDemoProfile describe(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody AdminDemoProfileRequest request) {
        return AdminDemoProfile.of(demos.describe(user.id(), id, request.name(), request.summary()), personas);
    }

    @DeleteMapping("/api/v1/admin/demo-profiles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "deleteAdminDemoProfile",
            summary = "Delete a demo profile",
            description = "Deletes the profile and its accounts, signing out everyone in it. Admins only (FR-ADM-14).")
    void delete(CurrentUser user, @PathVariable UUID id) {
        demos.delete(user.id(), id);
    }
}
