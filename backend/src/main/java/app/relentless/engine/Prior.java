package app.relentless.engine;

import java.time.LocalDate;

/**
 * The starting estimate Estimated BMR leans on when data is sparse (SPEC §5.3): {@code bmr.startKcal}
 * if set, otherwise Mifflin–St Jeor at the current trend weight × {@code bmr.priorFactor}.
 */
public record Prior(double kcal, Source source) {

    public enum Source {
        /** The user's own starting estimate, {@code bmr.startKcal}. */
        START_KCAL,
        /** Mifflin–St Jeor from the profile and trend weight, times {@code bmr.priorFactor}. */
        MIFFLIN_ST_JEOR
    }

    /** The prior on {@code day}, or null when there's no starting estimate and no profile to make one. */
    public static Prior on(LocalDate day, Double trendWeightKg, BodyProfile profile, EngineParams params) {
        if (params.bmrStartKcal() != null) {
            return new Prior(params.bmrStartKcal(), Source.START_KCAL);
        }
        Double mifflin = MifflinStJeor.kcal(profile, trendWeightKg, day);
        return mifflin == null ? null : new Prior(mifflin * params.bmrPriorFactor(), Source.MIFFLIN_ST_JEOR);
    }
}
