package app.relentless.engine;

import java.time.LocalDate;

/**
 * The starting estimate Estimated BMR leans on when data is sparse (SPEC §5.3): {@code bmr.startKcal}
 * if set, otherwise Mifflin–St Jeor at the person's weight × {@code bmr.priorFactor}. The method
 * says which weight: {@code evidence} takes it from the latest weigh-ins ({@link
 * EvidenceBmr#startingWeight}), {@code windowed} from the trend.
 */
public record Prior(double kcal, Source source, Weight weight) {

    public enum Source {
        /** The user's own starting estimate, {@code bmr.startKcal}. */
        START_KCAL,
        /** Mifflin–St Jeor from the profile and the person's weight, times {@code bmr.priorFactor}. */
        MIFFLIN_ST_JEOR
    }

    /**
     * The weight a starting estimate was worked out from.
     *
     * @param kg the weight
     * @param from the first of the weigh-ins it's the middle of, or null when it's the trend's
     * @param to the last of them: the same day as {@code from} when it's one weigh-in
     */
    public record Weight(double kg, LocalDate from, LocalDate to) {

        /** The trend weight, read as it stands. */
        public static Weight ofTrend(Double kg) {
            return kg == null ? null : new Weight(kg, null, null);
        }

        /** Whether it's read from weigh-ins, and not from the trend. */
        public boolean fromWeighIns() {
            return from != null;
        }
    }

    /**
     * The prior on {@code day} from the trend weight, or null when there's no starting estimate and
     * no profile to make one.
     */
    public static Prior on(LocalDate day, Double trendWeightKg, BodyProfile profile, EngineParams params) {
        return on(day, Weight.ofTrend(trendWeightKg), profile, params);
    }

    /**
     * The prior on {@code day}, or null when there's no starting estimate and no profile to make one.
     *
     * @param weight the person's weight, or null when nothing gives one
     */
    public static Prior on(LocalDate day, Weight weight, BodyProfile profile, EngineParams params) {
        if (params.bmrStartKcal() != null) {
            return new Prior(params.bmrStartKcal(), Source.START_KCAL, null);
        }
        Double mifflin = MifflinStJeor.kcal(profile, weight == null ? null : weight.kg(), day);
        return mifflin == null ? null : new Prior(mifflin * params.bmrPriorFactor(), Source.MIFFLIN_ST_JEOR, weight);
    }
}
