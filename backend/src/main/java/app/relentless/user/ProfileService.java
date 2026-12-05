package app.relentless.user;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {

    private final AppUserRepository users;
    private final RowLevelSecurity rowLevelSecurity;
    private final SealedValues sealed;

    public ProfileService(AppUserRepository users, RowLevelSecurity rowLevelSecurity, SealedValues sealed) {
        this.users = users;
        this.rowLevelSecurity = rowLevelSecurity;
        this.sealed = sealed;
    }

    @Transactional(readOnly = true)
    public ProfileResponse get(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return ProfileResponse.from(load(userId), sealed);
    }

    /**
     * The profile, read under the binding the caller's transaction already has: the user's own, or a
     * share a manager reads through (FR-SHR-07), which it never widens.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public ProfileResponse getBound(UUID userId) {
        return ProfileResponse.from(load(userId), sealed);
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
        if (request.gymWeightUnit() != null) {
            user.setGymWeightUnit(request.gymWeightUnit());
        }
        if (request.bodyWeightUnit() != null) {
            user.setBodyWeightUnit(request.bodyWeightUnit());
        }
        if (request.weekStart() != null) {
            user.setWeekStart(request.weekStart());
        }
        if (request.dob() != null) {
            user.setDob(sealed, request.dob());
        }
        if (request.sex() != null) {
            user.setSex(sealed, request.sex());
        }
        if (request.heightCm() != null) {
            user.setHeightCm(sealed, request.heightCm());
        }
        return ProfileResponse.from(users.saveAndFlush(user), sealed);
    }

    private AppUser load(UUID userId) {
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }
}
