package app.relentless.user;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Me", description = "Your profile (FR-ACC-04)")
class MeController {

    private final ProfileService profiles;

    MeController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    @Operation(operationId = "getProfile", summary = "Get your profile")
    ProfileResponse get(CurrentUser user) {
        return profiles.get(user.id());
    }

    @PatchMapping
    @Operation(
            operationId = "updateProfile",
            summary = "Update your profile",
            description = "Only the fields you send change.")
    ProfileResponse update(CurrentUser user, @Valid @RequestBody UpdateProfileRequest request) {
        return profiles.update(user.id(), request);
    }
}
