package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.settings.SettingsService;
import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * What a set records: the quantities its exercise asks for, each required, and nothing else
 * (FR-TRN-40), with the bodyweight a bodyweight exercise counts. Part of {@link WorkoutService}.
 */
@Component
class SetQuantities {

    private final Bodyweights bodyweights;
    private final SettingsService settings;

    SetQuantities(Bodyweights bodyweights, SettingsService settings) {
        this.bodyweights = bodyweights;
        this.settings = settings;
    }

    /** What a set holds, as given, before it's checked against what its exercise records. */
    record Quantities(
            BigDecimal loadEntered,
            WeightUnit unit,
            Integer reps,
            Integer durationSeconds,
            BigDecimal distanceMeters,
            Integer count,
            BigDecimal value) {}

    /**
     * Records a set's quantities: those its exercise records, each required, and nothing else
     * (FR-TRN-40). A set that records only that it was done needs none.
     */
    void record(
            UUID userId,
            WorkoutSession session,
            Exercise exercise,
            SetEntry set,
            Quantities q,
            BigDecimal bodyweightKg,
            BigDecimal bodyweightBefore,
            SetKind kind,
            BigDecimal rpe,
            Instant completedAt,
            Integer restSecondsActual,
            String notes) {
        List<SetRecord> records = exercise.getRecords();
        List<String> missing = new ArrayList<>();
        require(records, SetRecord.WEIGHT, q.loadEntered(), "the weight", missing);
        require(records, SetRecord.REPS, q.reps(), "the reps", missing);
        require(records, SetRecord.TIME, q.durationSeconds(), "the time", missing);
        require(records, SetRecord.DISTANCE, q.distanceMeters(), "the distance", missing);
        require(records, SetRecord.COUNT, q.count(), "the count", missing);
        require(records, SetRecord.NUMBER, q.value(), "the number", missing);
        if (!missing.isEmpty()) {
            throw problem(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "This exercise's sets record " + String.join(", ", missing) + ".");
        }
        boolean weight = records.contains(SetRecord.WEIGHT);
        BigDecimal bodyweight =
                weight ? bodyweightFor(userId, session, exercise, bodyweightKg, bodyweightBefore) : null;
        set.record(
                kind,
                weight ? q.loadEntered() : null,
                q.unit(),
                weight ? exercise.counted(q.unit().toKg(q.loadEntered()), bodyweight) : null,
                bodyweight,
                exercise.getWeightRule(),
                records.contains(SetRecord.REPS) ? q.reps() : null,
                rpe,
                completedAt,
                restSecondsActual,
                notes);
        set.quantities(
                records.contains(SetRecord.TIME) ? q.durationSeconds() : null,
                records.contains(SetRecord.DISTANCE) ? q.distanceMeters() : null,
                records.contains(SetRecord.COUNT) ? q.count() : null,
                records.contains(SetRecord.NUMBER) ? q.value() : null);
    }

    private static void require(
            List<SetRecord> records, SetRecord quantity, Object given, String name, List<String> missing) {
        if (records.contains(quantity) && given == null) {
            missing.add(name);
        }
    }

    private BigDecimal bodyweightFor(
            UUID userId, WorkoutSession session, Exercise exercise, BigDecimal given, BigDecimal kept) {
        if (!exercise.getWeightRule().needsBodyweight()) {
            return null;
        }
        if (given != null) {
            return TrainingMaths.kg(given);
        }
        if (kept != null) {
            return kept;
        }
        String source = settings.value(userId, "training.bodyweightSource").stringValue();
        return bodyweights
                .on(userId, session.getOccurredOn(), source)
                .map(TrainingMaths::kg)
                .orElseThrow(() -> problem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "This exercise counts your bodyweight. Weigh in, or enter your bodyweight with the set."));
    }

    static BigDecimal recounted(Exercise exercise, SetEntry set) {
        if (exercise.getWeightRule().needsBodyweight() && set.getBodyweightUsed() == null) {
            return set.getLoadCounted();
        }
        return exercise.counted(set.getLoadEntered(), set.getBodyweightUsed());
    }
}
