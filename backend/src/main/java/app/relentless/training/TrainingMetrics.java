package app.relentless.training;

import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.MetricInfo;
import app.relentless.stats.source.MetricProvider;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Training as stats metrics (SPEC §5.5), from {@link TrainingStats}: {@code training.volume}, {@code
 * training.volume.<session>} (Push, Pull), {@code training.volume.<exercise>} and {@code
 * training.e1rm.<exercise>}. An exercise is named as the exercise library names it, or by an alias;
 * underscores stand for spaces. A session name wins over an exercise of the same name.
 */
@Component
class TrainingMetrics implements MetricProvider {

    static final String VOLUME = "training.volume";
    static final String E1RM = "training.e1rm.";

    private final TrainingStats stats;
    private final ExerciseLookup exercises;
    private final WorkoutSessionRepository sessions;

    TrainingMetrics(TrainingStats stats, ExerciseLookup exercises, WorkoutSessionRepository sessions) {
        this.stats = stats;
        this.exercises = exercises;
        this.sessions = sessions;
    }

    @Override
    public boolean supports(String metric) {
        return metric.equals(VOLUME)
                || (metric.startsWith(VOLUME + ".") && metric.length() > VOLUME.length() + 1)
                || (metric.startsWith(E1RM) && metric.length() > E1RM.length());
    }

    @Override
    public MetricInfo info(String metric) {
        if (metric.startsWith(E1RM)) {
            return new MetricInfo("Estimated one-rep max", "kg", false);
        }
        return new MetricInfo("Training volume", "kg", true);
    }

    @Override
    public List<DailyValue> daily(UUID userId, String metric, LocalDate from, LocalDate to) {
        List<TrainingStats.DailyValue> values;
        if (metric.equals(VOLUME)) {
            values = stats.volume(userId, from, to, null, null);
        } else if (metric.startsWith(E1RM)) {
            values = stats.bestE1rm(userId, exercise(userId, name(metric, E1RM)), from, to);
        } else {
            String name = name(metric, VOLUME + ".");
            values = sessions.findNames(userId).stream().anyMatch(name::equalsIgnoreCase)
                    ? stats.volume(userId, from, to, name, null)
                    : stats.volume(userId, from, to, null, exercise(userId, name));
        }
        return values.stream()
                .map(v -> new DailyValue(
                        v.date(), v.value().doubleValue(), ProvenanceMix.of(Provenance.PRECISE, 1), false, false))
                .toList();
    }

    private UUID exercise(UUID userId, String name) {
        try {
            return exercises.resolve(userId, name);
        } catch (IllegalArgumentException e) {
            throw new InvalidWindowException(e.getMessage() + " (" + name + ")");
        }
    }

    private static String name(String metric, String prefix) {
        return metric.substring(prefix.length()).replace('_', ' ').strip();
    }
}
