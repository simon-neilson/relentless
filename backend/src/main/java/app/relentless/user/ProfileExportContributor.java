package app.relentless.user;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(10)
class ProfileExportContributor implements ExportContributor {

    private final AppUserRepository users;

    ProfileExportContributor(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public String section() {
        return "profile";
    }

    @Override
    public ProfileResponse export(UUID userId) {
        return users.findById(userId).map(ProfileResponse::from).orElseThrow(UserNotFoundException::new);
    }
}
