package app.relentless.consent;

import jakarta.validation.constraints.NotNull;
import java.util.EnumSet;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The current version of each consent document ({@code relentless.consent.versions}). Raising a
 * version after a material change asks every user to consent again (SPEC §9.4).
 */
@Validated
@ConfigurationProperties("relentless.consent")
public record ConsentProperties(@NotNull Map<ConsentKind, Integer> versions) {

    public ConsentProperties {
        if (versions == null || !versions.keySet().containsAll(EnumSet.allOf(ConsentKind.class))) {
            throw new IllegalArgumentException("relentless.consent.versions needs a version for every consent kind");
        }
        versions = Map.copyOf(versions);
    }

    public int currentVersion(ConsentKind kind) {
        return versions.get(kind);
    }
}
