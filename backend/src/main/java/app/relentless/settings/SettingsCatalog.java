package app.relentless.settings;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Every setting and its default, loaded at start-up from the versioned {@code settings/defaults.yml}
 * resource rather than Java constants (P1, FR-SET-01, FR-SET-02). The file is checked when it loads,
 * so a bad default stops the app from starting.
 */
@Component
public final class SettingsCatalog {

    static final String RESOURCE = "settings/defaults.yml";

    private final int version;
    private final Map<String, SettingDefinition> definitions;

    public SettingsCatalog() {
        this(new ClassPathResource(RESOURCE));
    }

    SettingsCatalog(Resource resource) {
        SettingsFile file = read(resource);
        Map<String, SettingDefinition> byKey = new LinkedHashMap<>();
        for (SettingDefinition definition : file.settings()) {
            validate(definition);
            if (byKey.put(definition.key(), definition) != null) {
                throw new IllegalStateException("Duplicate setting " + definition.key() + " in " + RESOURCE);
            }
        }
        this.version = file.version();
        this.definitions = byKey;
    }

    /** The version of the defaults file; raise it when defaults change. */
    public int version() {
        return version;
    }

    public Collection<SettingDefinition> all() {
        return definitions.values();
    }

    public Optional<SettingDefinition> find(String key) {
        return Optional.ofNullable(definitions.get(key));
    }

    private static SettingsFile read(Resource resource) {
        YAMLMapper mapper = YAMLMapper.builder()
                .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                // Optional flags such as `nullable` default to false when left out.
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .build();
        try (InputStream in = resource.getInputStream()) {
            return mapper.readValue(in, SettingsFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(SettingDefinition definition) {
        if (definition.key() == null || definition.key().isBlank() || definition.type() == null) {
            throw new IllegalStateException("Every setting in " + RESOURCE + " needs a key and a type");
        }
        if (definition.title() == null || definition.title().isBlank() || definition.category() == null) {
            throw new IllegalStateException(
                    "Setting " + definition.key() + " needs a title and a category, so it can be found (FR-SET-08)");
        }
        if (definition.type() == SettingType.CHOICE && definition.choices().isEmpty()) {
            throw new IllegalStateException("Setting " + definition.key() + " needs choices");
        }
        definition.problemWith(definition.defaultValue()).ifPresent(problem -> {
            throw new IllegalStateException("Default for " + definition.key() + " " + problem);
        });
    }

    record SettingsFile(int version, List<SettingDefinition> settings) {}
}
