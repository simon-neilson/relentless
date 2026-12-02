package app.relentless.logging;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The seeded measurement types, loaded at start-up from the versioned {@code
 * logging/measurement-types.yml} resource rather than Java constants (P1, FR-MEAS-01). The file is
 * checked when it loads, so a bad type stops the app from starting.
 */
@Component
public final class MeasurementTypeCatalog {

    static final String RESOURCE = "logging/measurement-types.yml";

    /** Matches the check on {@code measurement_type.key}. */
    static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private final List<Seed> types;

    public MeasurementTypeCatalog() {
        this(new ClassPathResource(RESOURCE));
    }

    MeasurementTypeCatalog(Resource resource) {
        CatalogFile file = read(resource);
        Set<String> keys = new HashSet<>();
        for (Seed seed : file.types()) {
            validate(seed);
            if (!keys.add(seed.key())) {
                throw new IllegalStateException("Duplicate measurement type " + seed.key() + " in " + RESOURCE);
            }
        }
        this.types = List.copyOf(file.types());
    }

    public List<Seed> all() {
        return types;
    }

    public Optional<Seed> find(String key) {
        return types.stream().filter(t -> t.key().equals(key)).findFirst();
    }

    private static CatalogFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .build()
                    .readValue(in, CatalogFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(Seed seed) {
        if (seed.key() == null || !KEY.matcher(seed.key()).matches()) {
            throw new IllegalStateException("Measurement type '" + seed.key() + "' in " + RESOURCE
                    + " must be lower case letters, digits and underscores");
        }
        if (seed.label() == null || seed.label().isBlank() || seed.unit() == null || seed.kind() == null) {
            throw new IllegalStateException("Measurement type " + seed.key() + " needs a label, unit and kind");
        }
        if (seed.definition() == null
                || seed.definition().what() == null
                || seed.definition().what().isBlank()) {
            throw new IllegalStateException("Measurement type " + seed.key() + " needs a definition saying what it is");
        }
        for (String unit : seed.accepts()) {
            if (!UnitConversion.canConvert(unit, seed.unit())) {
                throw new IllegalStateException("Measurement type " + seed.key() + " accepts " + unit
                        + ", which can't convert to " + seed.unit());
            }
        }
    }

    /**
     * One seeded type.
     *
     * @param accepts units it can also be entered in, converted to {@code unit}
     * @param sensitive values are stored with field-level encryption (SPEC §9.2)
     * @param purpose what the type is for, or null (FR-MEAS-01)
     */
    public record Seed(
            String key,
            String label,
            String unit,
            ValueKind kind,
            List<String> aliases,
            List<String> accepts,
            boolean sensitive,
            String purpose,
            SeedDefinition definition) {

        public Seed {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            accepts = accepts == null ? List.of() : List.copyOf(accepts);
        }
    }

    public record SeedDefinition(String what, String how, String timing, String equipment) {}

    record CatalogFile(int version, List<Seed> types) {}
}
