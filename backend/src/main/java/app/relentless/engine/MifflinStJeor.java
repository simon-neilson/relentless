package app.relentless.engine;

import app.relentless.user.Sex;
import java.time.LocalDate;
import java.time.Period;

/**
 * The Mifflin–St Jeor equation for resting energy use, the engine's starting estimate when {@code
 * bmr.startKcal} isn't set (SPEC §5.3):
 *
 * <pre>
 * kcal = 10 × weight (kg) + 6.25 × height (cm) − 5 × age (years) + s,   s = +5 male, −161 female
 * </pre>
 *
 * The coefficients are the published equation's, not settings: {@code bmr.priorFactor} scales the
 * result instead.
 */
public final class MifflinStJeor {

    private MifflinStJeor() {}

    /** The estimate on {@code day}, or null when the profile or the weight is missing. */
    public static Double kcal(BodyProfile profile, Double weightKg, LocalDate day) {
        if (weightKg == null || profile.dateOfBirth() == null || profile.sex() == null || profile.heightCm() == null) {
            return null;
        }
        int age = Period.between(profile.dateOfBirth(), day).getYears();
        double sexTerm = profile.sex() == Sex.MALE ? 5 : -161;
        return 10 * weightKg + 6.25 * profile.heightCm() - 5 * age + sexTerm;
    }
}
