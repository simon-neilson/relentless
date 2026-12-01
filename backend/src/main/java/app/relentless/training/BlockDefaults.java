package app.relentless.training;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The sets, reps and rest the coach gives each exercise in a block it builds, by the exercise's
 * role and what the block is for (FR-TRN-34). Versioned configuration in {@code
 * training/block-defaults.json}; the person's Training context overrides it through the coach.
 */
@Component
public final class BlockDefaults {

    static final String RESOURCE = "training/block-defaults.json";

    /** An exercise's job in a session. */
    public enum Role {
        MAIN,
        SECONDARY,
        ISOLATION,
        OTHER;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Role of(String key) {
            return Role.valueOf(key.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * @param restSeconds null for the exercise's own rest
     */
    public record Prescription(int sets, int repMin, int repMax, Integer restSeconds) {}

    /** What a block can be for, with the label the person sees. */
    public record Purpose(String key, String label) {}

    private final Map<Role, Prescription> roles;
    private final Map<String, PurposeFile> purposes;

    @Autowired
    public BlockDefaults() {
        this(new ClassPathResource(RESOURCE));
    }

    BlockDefaults(Resource resource) {
        DefaultsFile file = read(resource);
        Map<Role, Prescription> byRole = new LinkedHashMap<>();
        for (Role role : Role.values()) {
            Prescription p = file.roles() == null ? null : file.roles().get(role.key());
            if (p == null) {
                throw new IllegalStateException(RESOURCE + " has no " + role.key() + " role");
            }
            byRole.put(role, validate(role.key(), p));
        }
        if (file.purposes() == null || file.purposes().isEmpty()) {
            throw new IllegalStateException(RESOURCE + " has no purposes");
        }
        file.purposes().forEach((key, purpose) -> {
            if (purpose.roles() != null) {
                purpose.roles().forEach((role, p) -> {
                    Role.of(role);
                    validate(key + "." + role, p);
                });
            }
        });
        this.roles = byRole;
        this.purposes = new LinkedHashMap<>(file.purposes());
    }

    /** The purposes, in the file's order. */
    public List<Purpose> purposes() {
        return purposes.entrySet().stream()
                .map(e -> new Purpose(e.getKey(), e.getValue().label()))
                .toList();
    }

    public boolean isPurpose(String key) {
        return key != null && purposes.containsKey(key);
    }

    /** The role's sets, reps and rest, shifted by what the block is for. */
    public Prescription prescribe(String purpose, Role role) {
        PurposeFile shift = purpose == null ? null : purposes.get(purpose);
        if (shift != null && shift.roles() != null) {
            Prescription shifted = shift.roles().get(role.key());
            if (shifted != null) {
                return shifted;
            }
        }
        return roles.get(role);
    }

    private static Prescription validate(String where, Prescription p) {
        if (p.sets() < 1
                || p.sets() > 6
                || p.repMin() < 1
                || p.repMax() < p.repMin()
                || p.repMax() > 100
                || (p.restSeconds() != null && (p.restSeconds() < 0 || p.restSeconds() > 900))) {
            throw new IllegalStateException(RESOURCE + ": " + where + " is out of range");
        }
        return p;
    }

    private record PurposeFile(String label, Map<String, Prescription> roles) {}

    private record DefaultsFile(Map<String, Prescription> roles, Map<String, PurposeFile> purposes) {}

    private static DefaultsFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return JsonMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .build()
                    .readValue(in, DefaultsFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
