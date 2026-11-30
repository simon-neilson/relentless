package app.relentless.training;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The standard splits a block can start from (FR-TRN-23): Push/Pull/Legs + Upper/Lower,
 * Push/Pull/Legs, Upper/Lower, Full Body and the rest. Versioned configuration in {@code
 * training/split-templates.json}; every exercise is a key in the starter library.
 */
@Component
public final class SplitTemplates {

    static final String RESOURCE = "training/split-templates.json";

    private final Map<String, Template> byKey;

    @Autowired
    public SplitTemplates(ExerciseCatalog catalog) {
        this(new ClassPathResource(RESOURCE), catalog);
    }

    SplitTemplates(Resource resource, ExerciseCatalog catalog) {
        Map<String, Template> templates = new LinkedHashMap<>();
        for (Template template : read(resource).templates()) {
            validate(template, catalog);
            if (templates.put(template.key(), template) != null) {
                throw new IllegalStateException("Duplicate template " + template.key() + " in " + RESOURCE);
            }
        }
        this.byKey = templates;
    }

    public List<Template> all() {
        return List.copyOf(byKey.values());
    }

    public Optional<Template> find(String key) {
        return Optional.ofNullable(key == null ? null : byKey.get(key));
    }

    /** A split: its name becomes the block's name. */
    public record Template(String key, String name, String description, int weeks, List<Session> sessions) {}

    public record Session(String name, List<Item> exercises) {}

    /**
     * @param exercise a key in the starter library
     * @param restSeconds null for the exercise's own default rest
     */
    public record Item(String exercise, int sets, int repMin, int repMax, Integer restSeconds) {}

    private record TemplatesFile(List<Template> templates) {}

    private static TemplatesFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            TemplatesFile file = JsonMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .build()
                    .readValue(in, TemplatesFile.class);
            if (file.templates() == null || file.templates().isEmpty()) {
                throw new IllegalStateException(RESOURCE + " has no templates");
            }
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(Template t, ExerciseCatalog catalog) {
        if (t.key() == null
                || t.name() == null
                || t.name().isBlank()
                || t.name().length() > 60) {
            throw new IllegalStateException("Bad template " + t.key() + " in " + RESOURCE);
        }
        if (t.weeks() < 1
                || t.weeks() > 12
                || t.sessions() == null
                || t.sessions().isEmpty()
                || t.sessions().size() > 7) {
            throw new IllegalStateException("A template has 1 to 12 weeks and 1 to 7 sessions: " + t.key());
        }
        for (Session s : t.sessions()) {
            if (s.name() == null || s.name().isBlank() || s.name().length() > 40) {
                throw new IllegalStateException("Bad session name in " + t.key());
            }
            if (s.exercises() == null
                    || s.exercises().isEmpty()
                    || s.exercises().size() > 30) {
                throw new IllegalStateException("A session has 1 to 30 exercises: " + t.key());
            }
            for (Item i : s.exercises()) {
                if (catalog.find(i.exercise()).isEmpty()) {
                    throw new IllegalStateException("No starter exercise " + i.exercise() + " in " + t.key());
                }
                if (i.sets() < 1 || i.sets() > 6 || i.repMin() < 1 || i.repMin() > i.repMax() || i.repMax() > 100) {
                    throw new IllegalStateException("Bad sets or reps for " + i.exercise() + " in " + t.key());
                }
                if (i.restSeconds() != null && (i.restSeconds() < 0 || i.restSeconds() > 900)) {
                    throw new IllegalStateException("Bad rest for " + i.exercise() + " in " + t.key());
                }
            }
        }
    }
}
