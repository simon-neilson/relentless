package app.relentless.user;

import app.relentless.common.db.RowLevelSecurity;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    private final AppUserRepository users;
    private final RowLevelSecurity rowLevelSecurity;

    public ProfileService(AppUserRepository users, RowLevelSecurity rowLevelSecurity) {
        this.users = users;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional(readOnly = true)
    public ProfileResponse get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return ProfileResponse.from(load(userId));
    }

    @Transactional
    public ProfileResponse update(UUID userId, UpdateProfileRequest request) {
        rowLevelSecurity.bindUser(userId);
        AppUser user = load(userId);
        if (request.preferredName() != null) {
            user.setPreferredName(request.preferredName().strip());
        }
        if (request.timezone() != null) {
            user.setTimezone(request.timezone());
        }
        if (request.units() != null) {
            user.setUnits(request.units());
        }
        if (request.weekStart() != null) {
            user.setWeekStart(request.weekStart());
        }
        if (request.dob() != null) {
            user.setDob(request.dob());
        }
        if (request.sex() != null) {
            user.setSex(request.sex());
        }
        if (request.heightCm() != null) {
            user.setHeightCm(request.heightCm());
        }
        return ProfileResponse.from(users.saveAndFlush(user));
    }

    private AppUser load(UUID userId) {
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }
}
