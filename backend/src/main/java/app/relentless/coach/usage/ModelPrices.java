package app.relentless.coach.usage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * What each Claude model costs, from the versioned {@code coach/model-prices.yml} (P1), and the
 * estimated A$ cost of one call (SPEC §6.8).
 *
 * <p>A stand-in until the model catalogue of FR-AI-04 holds prices.
 */
// INTEGRATION(M4): delete with coach/model-prices.yml; prices live in M4's ai/models.yml.
@Component
public final class ModelPrices {

    static final String RESOURCE = "coach/model-prices.yml";
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final Logger log = LoggerFactory.getLogger(ModelPrices.class);

    /** US$ per million tokens. */
    public record Price(BigDecimal input, BigDecimal output, BigDecimal cacheRead, BigDecimal cacheWrite) {}

    record PricesFile(int version, BigDecimal audPerUsd, Map<String, Price> models) {}

    private final int version;
    private final BigDecimal audPerUsd;
    private final Map<String, Price> models;
    /** For a model the file doesn't list: the dearest one, so the budget errs towards pausing. */
    private final Price unknown;

    public ModelPrices() {
        this(new ClassPathResource(RESOURCE));
    }

    ModelPrices(Resource resource) {
        PricesFile file = read(resource);
        if (file.audPerUsd() == null || file.audPerUsd().signum() <= 0) {
            throw new IllegalStateException(RESOURCE + " needs a positive audPerUsd");
        }
        if (file.models() == null || file.models().isEmpty()) {
            throw new IllegalStateException(RESOURCE + " lists no models");
        }
        file.models().forEach((model, price) -> {
            if (price == null
                    || isNegativeOrMissing(price.input())
                    || isNegativeOrMissing(price.output())
                    || isNegativeOrMissing(price.cacheRead())
                    || isNegativeOrMissing(price.cacheWrite())) {
                throw new IllegalStateException("Model " + model + " in " + RESOURCE + " needs four prices");
            }
        });
        this.version = file.version();
        this.audPerUsd = file.audPerUsd();
        this.models = Map.copyOf(file.models());
        this.unknown = models.values().stream()
                .reduce((a, b) -> a.output().compareTo(b.output()) >= 0 ? a : b)
                .orElseThrow();
    }

    public int version() {
        return version;
    }

    public Optional<Price> find(String model) {
        return Optional.ofNullable(models.get(model));
    }

    /** The estimated cost of one call in A$, to six decimal places. */
    public BigDecimal costAud(String model, TokenUsage usage) {
        Price price = find(model).orElseGet(() -> {
            log.warn("No price for model {}; costing it as the dearest listed model", model);
            return unknown;
        });
        BigDecimal usd = perMillion(usage.inputTokens(), price.input())
                .add(perMillion(usage.outputTokens(), price.output()))
                .add(perMillion(usage.cacheReadTokens(), price.cacheRead()))
                .add(perMillion(usage.cacheWriteTokens(), price.cacheWrite()));
        return usd.multiply(audPerUsd).setScale(6, RoundingMode.HALF_UP);
    }

    private static BigDecimal perMillion(long tokens, BigDecimal usdPerMillion) {
        return BigDecimal.valueOf(tokens).multiply(usdPerMillion).divide(MILLION, 12, RoundingMode.HALF_UP);
    }

    private static boolean isNegativeOrMissing(BigDecimal value) {
        return value == null || value.signum() < 0;
    }

    private static PricesFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, PricesFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
