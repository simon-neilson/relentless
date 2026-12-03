package app.relentless.training;

import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import app.relentless.user.WeightUnit;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The gym-weights default an exercise without its own unit follows (FR-TRN-49). */
@Component
class GymUnits {

    private final AppUserRepository users;

    GymUnits(AppUserRepository users) {
        this.users = users;
    }

    WeightUnit gymDefault(UUID userId) {
        return users.findById(userId).map(AppUser::getGymWeightUnit).orElse(WeightUnit.KG);
    }

    /** The unit {@code exercise}'s weights are in for this person. */
    WeightUnit of(UUID userId, Exercise exercise) {
        return exercise.unit(gymDefault(userId));
    }
}
