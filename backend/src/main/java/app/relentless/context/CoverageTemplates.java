package app.relentless.context;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The default coverage checklists, loaded at start-up from the versioned {@code
 * context/coverage-templates.yml} resource rather than Java constants (P1, FR-INT-01). The file is
 * checked when it loads, so a bad checklist stops the app from starting.
 */
@Component
public final class CoverageTemplates {

    static final String RESOURCE = "context/coverage-templates.yml";

    /** Starts the key of every item a user adds, so no default item may use it. */
    static final String OWN_KEY_PREFIX = "own_";

    static final int MAX_LABEL = 120;
    static final int MAX_HINT = 300;
    static final int MAX_REVIEW_DAYS = 3650;

    /** Matches the check on {@code coverage_state.item_key}. */
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private final Map<String, Checklist> bySectionType;
    private final CoverageMaths maths;

    @Autowired
    public CoverageTemplates(SectionTemplates sections) {
        this(new ClassPathResource(RESOURCE), sections);
    }

    CoverageTemplates(Resource resource, SectionTemplates sections) {
        TemplatesFile file = read(resource);
        this.maths = maths(file);
        Map<String, Checklist> checklists = new LinkedHashMap<>();
        for (ChecklistEntry entry : file.checklists() == null ? List.<ChecklistEntry>of() : file.checklists()) {
            if (sections.find(entry.section()).isEmpty()) {
                throw invalid("Checklist '" + entry.section() + "' isn't for a default section type");
            }
            if (checklists.put(entry.section(), checklist(entry)) != null) {
                throw invalid("Section " + entry.section() + " has two checklists");
            }
        }
        for (SectionTemplate section : sections.all()) {
            if (!checklists.containsKey(section.type())) {
                throw invalid("Section " + section.type() + " has no checklist");
            }
        }
        this.bySectionType = checklists;
    }

    /** The default checklist of a section type; empty for a type the user added. */
    public Optional<Checklist> find(String sectionType) {
        return Optional.ofNullable(bySectionType.get(sectionType));
    }

    CoverageMaths maths() {
        return maths;
    }

    private static TemplatesFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, TemplatesFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static CoverageMaths maths(TemplatesFile file) {
        Weights weights = file.weights();
        if (weights == null
                || weights.core() == null
                || weights.useful() == null
                || weights.core() < 1
                || weights.useful() < 0) {
            throw invalid("'weights' needs a core weight of at least 1 and a useful weight of at least 0");
        }
        if (file.partialCredit() == null || file.partialCredit() < 0 || file.partialCredit() > 1) {
            throw invalid("'partialCredit' must be between 0 and 1");
        }
        return new CoverageMaths(weights.core(), weights.useful(), file.partialCredit());
    }

    private static Checklist checklist(ChecklistEntry entry) {
        String section = entry.section();
        checkReviewDays(entry.reviewDays(), "Section " + section);
        if (entry.items() == null || entry.items().isEmpty()) {
            throw invalid("Section " + section + " has no checklist items");
        }
        Set<String> keys = new HashSet<>();
        List<ChecklistItem> items = new ArrayList<>();
        for (ItemEntry item : entry.items()) {
            String name = "Item '" + item.key() + "' of " + section;
            if (item.key() == null
                    || !KEY.matcher(item.key()).matches()
                    || item.key().startsWith(OWN_KEY_PREFIX)) {
                throw invalid(name + " needs a key of lower case letters, digits and underscores that doesn't start"
                        + " with " + OWN_KEY_PREFIX);
            }
            if (!keys.add(item.key())) {
                throw invalid(name + " is there twice");
            }
            if (item.label() == null || item.label().isBlank() || item.label().length() > MAX_LABEL) {
                throw invalid(name + " needs a label of at most " + MAX_LABEL + " characters");
            }
            if (item.hint() == null || item.hint().isBlank() || item.hint().length() > MAX_HINT) {
                throw invalid(name + " needs a hint of at most " + MAX_HINT + " characters");
            }
            checkReviewDays(item.reviewDays(), name);
            items.add(new ChecklistItem(
                    item.key(),
                    item.label(),
                    item.hint(),
                    importance(item.importance(), name),
                    item.reviewDays(),
                    false));
        }
        return new Checklist(section, entry.reviewDays(), List.copyOf(items));
    }

    private static Importance importance(String value, String name) {
        if ("core".equals(value) || "useful".equals(value)) {
            return Importance.valueOf(value.toUpperCase(Locale.ROOT));
        }
        throw invalid(name + " needs an importance of core or useful");
    }

    private static void checkReviewDays(Integer days, String name) {
        if (days != null && (days < 1 || days > MAX_REVIEW_DAYS)) {
            throw invalid(name + " has a reviewDays that isn't between 1 and " + MAX_REVIEW_DAYS);
        }
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException(message + " (" + RESOURCE + ")");
    }

    record TemplatesFile(int version, Weights weights, Double partialCredit, List<ChecklistEntry> checklists) {}

    record Weights(Integer core, Integer useful) {}

    record ChecklistEntry(String section, Integer reviewDays, List<ItemEntry> items) {}

    record ItemEntry(String key, String label, String hint, String importance, Integer reviewDays) {}
}
