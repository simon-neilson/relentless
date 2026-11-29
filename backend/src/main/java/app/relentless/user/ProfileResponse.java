package app.relentless.user;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ProfileResponse(
        UUID id,
        String email,
        String preferredName,
        String timezone,
        Units units,
        DayOfWeek weekStart,
        LocalDate dob,
        Sex sex,
        BigDecimal heightCm,
        Instant createdAt) {

    static ProfileResponse from(AppUser user) {
        return new ProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getPreferredName(),
                user.getTimezone(),
                user.getUnits(),
                user.getWeekStart(),
                user.getDob(),
                user.getSex(),
                user.getHeightCm(),
                user.getCreatedAt());
    }
}
