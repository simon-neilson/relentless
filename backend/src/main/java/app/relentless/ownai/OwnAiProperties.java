package app.relentless.ownai;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * A person's own AI ({@code relentless.own-ai}, SPEC §4.24).
 *
 * @param enabled shows the feature and lets connections be used (FR-OWN-11); off until it's ready
 * @param maxResponse the longest answer read from a provider (FR-OWN-07)
 * @param checkTimeout how long each request of the ability check may take (FR-OWN-03)
 * @param allowLocalAddresses tests only: lets a self-hosted address be plain http on this machine.
 *     Prod refuses to start with it (FR-OWN-07).
 */
@Validated
@ConfigurationProperties("relentless.own-ai")
public record OwnAiProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("4MB") @NotNull DataSize maxResponse,
        @DefaultValue("20s") @NotNull Duration checkTimeout,
        @DefaultValue("false") boolean allowLocalAddresses) {}
