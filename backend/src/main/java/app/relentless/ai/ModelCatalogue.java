package app.relentless.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The models tasks can use, with their prices and capabilities (FR-AI-04). It's configuration, in
 * the versioned {@code ai/models.yml}, so adding a model is a config change. The file is checked
 * when it loads, and against Anthropic's Models API at start-up ({@link ModelCatalogueCheck}).
 */
@Component
public final class ModelCatalogue {

    static final String RESOURCE = "ai/models.yml";
    static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");
    static final Set<String> TIERS = Set.of("quick", "everyday", "strongest");

    private final Map<String, Model> models;
    private final BigDecimal audPerUsd;

    public ModelCatalogue() {
        this(new ClassPathResource(RESOURCE));
    }

    ModelCatalogue(Resource resource) {
        CatalogueFile file = read(resource);
        if (file.audPerUsd() == null || file.audPerUsd().signum() <= 0) {
            throw new IllegalStateException(RESOURCE + " needs a positive audPerUsd");
        }
        Map<String, Model> byId = new LinkedHashMap<>();
        for (Model model : file.models()) {
            validate(model);
            if (byId.put(model.id(), model) != null) {
                throw new IllegalStateException("Duplicate model " + model.id() + " in " + RESOURCE);
            }
        }
        this.models = byId;
        this.audPerUsd = file.audPerUsd();
    }

    public List<Model> all() {
        return List.copyOf(models.values());
    }

    public Optional<Model> find(String id) {
        return Optional.ofNullable(id == null ? null : models.get(id));
    }

    public Model get(String id) {
        return find(id).orElseThrow(() -> new IllegalArgumentException("Unknown model " + id));
    }

    /** Converts the US$ prices to A$ for the usage ledger. */
    public BigDecimal audPerUsd() {
        return audPerUsd;
    }

    private static CatalogueFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .build()
                    .readValue(in, CatalogueFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }

    private static void validate(Model model) {
        if (model.id() == null || model.id().isBlank() || model.label() == null) {
            throw new IllegalStateException("Every model in " + RESOURCE + " needs an id and a label");
        }
        Prices p = model.prices();
        if (p == null
                || negative(p.input())
                || negative(p.output())
                || negative(p.cacheWrite())
                || negative(p.cacheRead())) {
            throw new IllegalStateException("Model " + model.id() + " needs four prices of zero or more");
        }
        if (model.efforts() == null || model.efforts().isEmpty() || !EFFORTS.containsAll(model.efforts())) {
            throw new IllegalStateException("Model " + model.id() + " lists an unknown effort level");
        }
        if (model.tier() == null || !TIERS.contains(model.tier())) {
            throw new IllegalStateException("Model " + model.id() + " needs a tier: quick, everyday or strongest");
        }
    }

    private static boolean negative(BigDecimal value) {
        return value == null || value.signum() < 0;
    }

    /** US$ per million tokens. */
    public record Prices(BigDecimal input, BigDecimal output, BigDecimal cacheWrite, BigDecimal cacheRead) {}

    /**
     * @param images it reads photos
     * @param efforts the effort levels it accepts
     * @param serverFallback it supports Anthropic's server-side fallback on a refusal (§6.6)
     * @param tier {@code quick}, {@code everyday} or {@code strongest}: which of a person's own AI
     *     models stands in for it (FR-OWN-02)
     */
    public record Model(
            String id,
            String label,
            Prices prices,
            boolean images,
            List<String> efforts,
            boolean serverFallback,
            String tier) {}

    record CatalogueFile(int version, BigDecimal audPerUsd, List<Model> models) {}
}
