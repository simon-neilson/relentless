package app.relentless.user;

import app.relentless.common.validation.TimeZoneId;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;

/** Partial update: only the fields that are present and not null change. Email changes come later (FR-ACC-06). */
public record UpdateProfileRequest(
        @Size(min = 1, max = 50) String preferredName,
        @TimeZoneId String timezone,
        Units units,
        WeightUnit gymWeightUnit,
        WeightUnit bodyWeightUnit,
        DayOfWeek weekStart,
        @Past LocalDate dob,
        Sex sex,

        @DecimalMin("50.0") @DecimalMax("272.0") @Digits(integer = 3, fraction = 1)
        BigDecimal heightCm) {}
