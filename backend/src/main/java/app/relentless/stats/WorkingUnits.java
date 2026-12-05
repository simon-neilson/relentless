package app.relentless.stats;

import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.user.ProfileService;
import app.relentless.user.WeightUnit;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Show the working in the person's body-weight unit (SPEC FR-MEAS-02, D63): the sentences as
 * they're written, and the figures given in kg once it's worked out. The maths stays in kg.
 */
@Component
public class WorkingUnits {

    private final ProfileService profiles;

    WorkingUnits(ProfileService profiles) {
        this.profiles = profiles;
    }

    /** {@code work}, with any working it writes in the person's body-weight unit. */
    public <T> T in(UUID userId, Supplier<T> work) {
        WeightUnit unit = profiles.get(userId).bodyWeightUnit();
        if (unit == null || unit == WeightUnit.KG) {
            return work.get();
        }
        return ScopedValue.where(BodyUnit.UNIT, unit).call(work::get);
    }

    /** A working made inside {@link #in}, with its figures in kg shown in the unit. */
    public static Explanation shown(Explanation explanation) {
        return explanation == null ? null : ExplanationUnits.in(explanation);
    }

    /** A figure given in {@code unit}, as shown inside {@link #in}: converted when it's a weight. */
    public static Double shown(Double value, String unit) {
        Double shown = BodyUnit.value(value, unit);
        return shown == null || shown.equals(value) ? shown : Explainer.r2(shown);
    }

    /** {@code unit} as shown inside {@link #in}: lb for kg where the unit is pounds. */
    public static String shownUnit(String unit) {
        return BodyUnit.label(unit);
    }
}
