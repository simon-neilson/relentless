package app.relentless.user;

import app.relentless.common.crypto.SealedValues;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ProfileResponse(
        UUID id,
        String email,
        @Schema(nullable = true) String preferredName,
        String timezone,
        Units units,

        @Schema(description = "Gym weights' default unit; an exercise can have its own (FR-TRN-49)")
        WeightUnit gymWeightUnit,

        @Schema(description = "Body weight's unit (FR-MEAS-02)")
        WeightUnit bodyWeightUnit,

        DayOfWeek weekStart,
        @Schema(nullable = true) LocalDate dob,
        @Schema(nullable = true) Sex sex,
        @Schema(nullable = true) BigDecimal heightCm,
        Instant createdAt,

        @Schema(description = "A shared demo account of made-up data (FR-ACC-12)")
        boolean demo) {

    static ProfileResponse from(AppUser user, SealedValues sealed) {
        return new ProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getPreferredName(),
                user.getTimezone(),
                user.getUnits(),
                user.getGymWeightUnit(),
                user.getBodyWeightUnit(),
                user.getWeekStart(),
                user.getDob(sealed),
                user.getSex(sealed),
                user.getHeightCm(sealed),
                user.getCreatedAt(),
                user.isDemo());
    }
}
