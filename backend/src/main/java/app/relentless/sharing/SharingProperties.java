package app.relentless.sharing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The operator's switch for sharing with a manager while it's built ({@code relentless.sharing},
 * SPEC FR-SHR-12). Off, every sharing and People endpoint answers 404.
 *
 * @param maxManagersPerPerson the most managers one person can share with (FR-SHR-04)
 */
@ConfigurationProperties("relentless.sharing")
public record SharingProperties(
        boolean enabled, @DefaultValue("5") int maxManagersPerPerson) {}
