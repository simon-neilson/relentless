package app.relentless.sync;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Friendly names for the devices and apps a hub reports (FR-MET-01, FR-DEV-07), loaded at start-up
 * from {@code sync/source-names.yml}. Configuration, not code, so no device or app is named in Java
 * or in the clients: they show the names this gives. Display only (FR-DEV-06). The file is checked as
 * it loads, so a bad entry stops the app from starting.
 */
@Component
public final class SourceNames {

    static final String RESOURCE = "sync/source-names.yml";

    /** Device families, longest prefix first, so the most specific match wins. */
    private final List<Family> families;

    private final Map<String, String> apps;

    @Autowired
    public SourceNames() {
        this(new ClassPathResource(RESOURCE));
    }

    SourceNames(Resource resource) {
        NamesFile file = read(resource);
        if (file.version() == null || file.version() < 1) {
            throw invalid("'version' must be a positive number");
        }
        List<Family> families = file.devices() == null ? List.of() : file.devices();
        for (Family family : families) {
            if (family.prefix() == null || family.prefix().isBlank()) {
                throw invalid("A device has no prefix");
            }
            if (family.name() == null || family.name().isBlank()) {
                throw invalid("Device " + family.prefix() + " has no name");
            }
        }
        this.families = families.stream()
                .map(f -> new Family(
                        f.prefix().trim().toUpperCase(Locale.ROOT), f.name().trim()))
                .sorted(Comparator.comparingInt((Family f) -> f.prefix().length())
                        .reversed())
                .toList();
        Map<String, String> apps = new LinkedHashMap<>();
        if (file.apps() != null) {
            file.apps().forEach((app, name) -> {
                if (app == null || app.isBlank() || name == null || name.isBlank()) {
                    throw invalid("App " + app + " needs a package and a name");
                }
                apps.put(app.trim(), name.trim());
            });
        }
        this.apps = Map.copyOf(apps);
    }

    /** A device's friendly name, or the model as the hub gave it; null for none. */
    public @Nullable String device(@Nullable String model) {
        if (model == null || model.isBlank()) {
            return null;
        }
        String m = model.trim().toUpperCase(Locale.ROOT);
        return families.stream()
                .filter(f -> m.startsWith(f.prefix()))
                .map(Family::name)
                .findFirst()
                .orElse(model.trim());
    }

    /** An app's friendly name, or its package as the hub gave it; null for none. */
    public @Nullable String app(@Nullable String app) {
        if (app == null || app.isBlank()) {
            return null;
        }
        return apps.getOrDefault(app.trim(), app.trim());
    }

    /** What to call a source: its device where the hub names one, else its app. */
    public @Nullable String of(@Nullable String device, @Nullable String app) {
        String name = device(device);
        return name != null ? name : app(app);
    }

    private static NamesFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, NamesFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(RESOURCE + ": " + message);
    }

    record NamesFile(Integer version, List<Family> devices, Map<String, String> apps) {}

    record Family(String prefix, String name) {}
}
