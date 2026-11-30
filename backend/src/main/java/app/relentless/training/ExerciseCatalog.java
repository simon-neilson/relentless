package app.relentless.training;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The starter exercise library that every account can add from (FR-TRN-02). It's versioned
 * configuration in {@code training/exercise-catalog.json}: gym-standard names, with Relentless's own
 * muscle keys and weight rules. The muscles are checked against the database's system muscles by
 * the integration tests.
 */
@Component
public final class ExerciseCatalog {

    static final String RESOURCE = "training/exercise-catalog.json";

    /** Shown where the starter library is listed. */
    static final String CREDIT = "Starter exercises checked against free-exercise-db, which is in the public domain.";

    private final Map<String, Entry> byKey;

    public ExerciseCatalog() {
        this(new ClassPathResource(RESOURCE));
    }

    ExerciseCatalog(Resource resource) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        for (Entry entry : read(resource).exercises()) {
            validate(entry);
            if (entries.put(entry.key(), entry) != null) {
                throw new IllegalStateException("Duplicate key " + entry.key() + " in " + RESOURCE);
            }
            for (String name : entry.names()) {
                if (!names.add(ExerciseService.normal(name))) {
                    throw new IllegalStateException("Duplicate name or alias " + name + " in " + RESOURCE);
                }
            }
        }
        this.byKey = entries;
    }

    public List<Entry> all() {
        return List.copyOf(byKey.values());
    }

    public Optional<Entry> find(String key) {
        return Optional.ofNullable(key == null ? null : byKey.get(key));
    }

    /**
     * One starter exercise.
     *
     * @param sourceId the matching exercise in free-exercise-db, where there is one
     */
    public record Entry(
            String key,
            String name,
            List<String> aliases,
            Equipment equipment,
            WeightRule weightRule,
            BigDecimal weightStep,
            List<String> primaryMuscles,
            List<String> secondaryMuscles,
            String notes,
            String sourceId) {

        public Entry {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            primaryMuscles = primaryMuscles == null ? List.of() : List.copyOf(primaryMuscles);
            secondaryMuscles = secondaryMuscles == null ? List.of() : List.copyOf(secondaryMuscles);
            notes = notes == null ? "" : notes;
        }

        /** The name and every alias. */
        List<String> names() {
            List<String> all = new ArrayList<>();
            all.add(name);
            all.addAll(aliases);
            return all;
        }
    }

    private record CatalogFile(List<Entry> exercises) {}

    private static CatalogFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            CatalogFile file = JsonMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .build()
                    .readValue(in, CatalogFile.class);
            if (file.exercises() == null || file.exercises().isEmpty()) {
                throw new IllegalStateException(RESOURCE + " has no exercises");
            }
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(Entry e) {
        if (e.key() == null || !e.key().matches("^[a-z][a-z0-9_]{0,59}$")) {
            throw new IllegalStateException("Bad key " + e.key() + " in " + RESOURCE);
        }
        if (e.name() == null || e.name().isBlank() || e.name().length() > ExerciseApi.MAX_NAME) {
            throw new IllegalStateException("Bad name for " + e.key());
        }
        if (e.aliases().size() > ExerciseApi.MAX_ALIASES) {
            throw new IllegalStateException("Too many aliases for " + e.key());
        }
        if (e.equipment() == null || e.weightRule() == null || e.weightRule() == WeightRule.BASE_PLUS) {
            throw new IllegalStateException("Equipment and a rule without a base are needed for " + e.key());
        }
        if (e.weightStep() == null
                || e.weightStep().signum() <= 0
                || e.weightStep().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalStateException("Bad weight step for " + e.key());
        }
        if (e.primaryMuscles().isEmpty()) {
            throw new IllegalStateException("No primary muscle for " + e.key());
        }
    }
}
