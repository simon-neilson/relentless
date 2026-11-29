package app.relentless.user;

import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Profile values a new account starts with (application.yml, {@code relentless.profile-defaults}). */
@Validated
@ConfigurationProperties("relentless.profile-defaults")
public record ProfileDefaults(@NotNull Units units, @NotNull DayOfWeek weekStart) {}
