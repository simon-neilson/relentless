package app.relentless.user;

import app.relentless.common.crypto.SealedValues;
import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(10)
class ProfileExportContributor implements ExportContributor {

    private final AppUserRepository users;
    private final SealedValues sealed;

    ProfileExportContributor(AppUserRepository users, SealedValues sealed) {
        this.users = users;
        this.sealed = sealed;
    }

    @Override
    public String section() {
        return "profile";
    }

    @Override
    public ProfileResponse export(UUID userId) {
        return users.findById(userId)
                .map(user -> ProfileResponse.from(user, sealed))
                .orElseThrow(UserNotFoundException::new);
    }
}
