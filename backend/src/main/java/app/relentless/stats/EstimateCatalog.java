package app.relentless.stats;

import app.relentless.user.Sex;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The equations that estimate a figure from measurements (FR-MEAS-06), read from the {@code
 * stats/estimates.yml} resource rather than Java constants, so a new one is data, not code.
 */
public final class EstimateCatalog {

    static final String RESOURCE = "stats/estimates.yml";

    /** Inputs that come from the profile rather than a measurement type. */
    public static final Set<String> PROFILE_INPUTS = Set.of("age", "height", "bmi");

    static final String CONSTANT = "constant";

    private static final Pattern KEY = Pattern.compile("[a-z][a-zA-Z0-9]{0,39}");

    private static volatile EstimateCatalog standard;

    private final int weightDays;
    private final List<Equation> equations;

    EstimateCatalog(Resource resource) {
        CatalogFile file = read(resource);
        if (file.weightDays() < 0) {
            throw new IllegalStateException(RESOURCE + ": weightDays can't be negative");
        }
        Set<String> keys = new HashSet<>();
        for (Equation equation : file.equations()) {
            validate(equation);
            if (!keys.add(equation.key())) {
                throw new IllegalStateException("Duplicate equation " + equation.key() + " in " + RESOURCE);
            }
        }
        for (Equation equation : file.equations()) {
            if (equation.companion() != null && !keys.contains(equation.companion())) {
                throw new IllegalStateException(RESOURCE + ": " + equation.key() + "'s companion "
                        + equation.companion() + " isn't an equation");
            }
        }
        this.weightDays = file.weightDays();
        this.equations = List.copyOf(file.equations());
    }

    /** The equations on the classpath, for code that has no bean to hand. */
    public static EstimateCatalog standard() {
        EstimateCatalog s = standard;
        if (s == null) {
            synchronized (EstimateCatalog.class) {
                s = standard;
                if (s == null) {
                    s = new EstimateCatalog(new ClassPathResource(RESOURCE));
                    standard = s;
                }
            }
        }
        return s;
    }

    public List<Equation> all() {
        return equations;
    }

    public Optional<Equation> find(String key) {
        return equations.stream().filter(e -> e.key().equals(key)).findFirst();
    }

    /** How far from the day a weight can be for BMI. */
    public int weightDays() {
        return weightDays;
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

    private static void validate(Equation e) {
        String where = RESOURCE + ": equation " + e.key();
        if (e.key() == null || !KEY.matcher(e.key()).matches()) {
            throw new IllegalStateException(where + " needs a key of letters and digits, starting lower case");
        }
        if (e.label() == null || e.label().isBlank() || e.unit() == null || e.form() == null) {
            throw new IllegalStateException(where + " needs a label, unit and form");
        }
        if (e.source() == null
                || e.source().isBlank()
                || e.about() == null
                || e.about().isBlank()) {
            throw new IllegalStateException(where + " needs a source and says what it is (FR-MEAS-06)");
        }
        if (e.inputs().isEmpty()) {
            throw new IllegalStateException(where + " needs inputs");
        }
        if (e.form() == Form.RATIO) {
            if (e.inputs().size() != 2
                    || e.inputs().contains("bmi")
                    || e.inputs().contains("age")) {
                throw new IllegalStateException(
                        where + ": a ratio has two inputs, a measurement and another or height");
            }
            return;
        }
        if (e.coefficients().isEmpty()) {
            throw new IllegalStateException(where + " needs coefficients for at least one sex");
        }
        for (Map.Entry<Sex, Map<String, Double>> bySex : e.coefficients().entrySet()) {
            for (String input : bySex.getValue().keySet()) {
                if (!input.equals(CONSTANT) && !e.inputs().contains(input)) {
                    throw new IllegalStateException(
                            where + ": coefficient " + input + " for " + bySex.getKey() + " isn't one of its inputs");
                }
            }
            // A linear equation needs its error band for every sex it has coefficients for: an
            // estimate always shows its range (FR-MEAS-06).
            Double band = e.errorBand().get(bySex.getKey());
            if (band == null || band <= 0) {
                throw new IllegalStateException(where + " needs an error band for " + bySex.getKey());
            }
        }
        if (e.lowersWithMuscle() != null && !e.inputs().contains(e.lowersWithMuscle())) {
            throw new IllegalStateException(where + ": lowersWithMuscle must be one of its inputs");
        }
    }

    /** Linear: Σ coefficient × input + constant. Ratio: the first input ÷ the second. */
    public enum Form {
        LINEAR,
        RATIO;

        @com.fasterxml.jackson.annotation.JsonCreator
        static Form of(String value) {
            return Form.valueOf(value.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** A range an equation was made for, both ends included. */
    public record Range(Double min, Double max) {

        boolean contains(double value) {
            return (min == null || value >= min) && (max == null || value <= max);
        }
    }

    /** A reference line, such as 130 cm² for visceral obesity. */
    public record Line(double value, String label) {}

    /**
     * One equation.
     *
     * @param inputs measurement type keys, or age, height or bmi
     * @param coefficients for a linear equation, each input's coefficient and the constant, per sex
     * @param errorBand ± in the unit, per sex: the source's 95% limits of agreement
     * @param lowersWithMuscle an input that stands for fat under the skin, or null
     * @param muscleRise how much that input has to grow, in its unit, before the estimate says its
     *     fall may be muscle
     * @param companion another equation shown beside this one, or null
     * @param compareWith a measurement type that measures the same thing (a scan), shown beside the
     *     estimate for comparison and never mixed into it, or null
     */
    public record Equation(
            String key,
            String label,
            String unit,
            int decimals,
            Form form,
            List<String> inputs,
            Map<Sex, Map<String, Double>> coefficients,
            Map<Sex, Double> errorBand,
            Range ages,
            Range bmis,
            List<Line> lines,
            String lowersWithMuscle,
            Double muscleRise,
            String companion,
            String compareWith,
            String about,
            String source,
            String sourceNote,
            String population,
            String errorNote) {

        public Equation {
            inputs = inputs == null ? List.of() : List.copyOf(inputs);
            coefficients = coefficients == null ? Map.of() : Map.copyOf(coefficients);
            errorBand = errorBand == null ? Map.of() : Map.copyOf(errorBand);
            lines = lines == null ? List.of() : List.copyOf(lines);
            muscleRise = muscleRise == null ? Double.valueOf(0.5) : muscleRise;
        }

        /** The stats metric for this equation (§5.5). */
        public String metric() {
            return "estimate." + key;
        }

        /** The measurement types it needs, in order. */
        public List<String> measurementInputs() {
            return inputs.stream().filter(i -> !PROFILE_INPUTS.contains(i)).toList();
        }
    }

    record CatalogFile(int version, int weightDays, List<Equation> equations) {
        CatalogFile {
            equations = equations == null ? List.of() : equations;
        }
    }
}
