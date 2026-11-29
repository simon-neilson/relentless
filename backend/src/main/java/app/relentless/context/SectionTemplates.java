package app.relentless.context;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The default context section types, loaded at start-up from the versioned {@code
 * context/section-templates.yml} resource rather than Java constants (P1, FR-CTX-02). The file is
 * checked when it loads, so a bad template stops the app from starting.
 */
@Component
public final class SectionTemplates {

    static final String RESOURCE = "context/section-templates.yml";

    /** Matches the check on {@code context_section.type}. */
    private static final Pattern TYPE = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private final Map<String, SectionTemplate> byType;
    private final List<String> tasks;

    public SectionTemplates() {
        this(new ClassPathResource(RESOURCE));
    }

    SectionTemplates(Resource resource) {
        TemplatesFile file = read(resource);
        Map<String, SectionTemplate> templates = new LinkedHashMap<>();
        for (SectionTemplate template : file.sections()) {
            validate(template, file.tasks());
            if (templates.put(template.type(), template) != null) {
                throw new IllegalStateException("Duplicate section type " + template.type() + " in " + RESOURCE);
            }
        }
        this.byType = templates;
        this.tasks = List.copyOf(file.tasks());
    }

    /** The key of every AI task a section can feed (SPEC §6.2). */
    public List<String> tasks() {
        return tasks;
    }

    /** Every default type, in the order sections are shown. */
    public Collection<SectionTemplate> all() {
        return byType.values();
    }

    public Optional<SectionTemplate> find(String type) {
        return Optional.ofNullable(byType.get(type));
    }

    private static TemplatesFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    // `sensitive` is false when left out.
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .build()
                    .readValue(in, TemplatesFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(SectionTemplate template, List<String> knownTasks) {
        if (template.type() == null || !TYPE.matcher(template.type()).matches()) {
            throw new IllegalStateException("Section type '" + template.type() + "' in " + RESOURCE
                    + " must be lower case letters, digits and underscores");
        }
        if (template.title() == null || template.title().isBlank()) {
            throw new IllegalStateException("Section " + template.type() + " needs a title");
        }
        if (template.covers() == null || template.covers().isBlank()) {
            throw new IllegalStateException("Section " + template.type() + " needs a 'covers' hint");
        }
        if (template.tasks() == null || !knownTasks.containsAll(template.tasks())) {
            throw new IllegalStateException("Section " + template.type() + " names a task that isn't in 'tasks'");
        }
    }

    record TemplatesFile(int version, List<String> tasks, List<SectionTemplate> sections) {}
}
