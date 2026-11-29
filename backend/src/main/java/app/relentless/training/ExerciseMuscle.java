package app.relentless.training;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;

/** One muscle an exercise works, and how (FR-TRN-03). */
@Embeddable
public record ExerciseMuscle(
        @Column(nullable = false) UUID muscleId,
        @Column(nullable = false) UUID userId,

        @Enumerated(EnumType.STRING) @Column(nullable = false)
        MuscleRole role) {}
