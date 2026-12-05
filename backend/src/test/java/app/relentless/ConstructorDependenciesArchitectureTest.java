package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

/**
 * No Spring bean takes more than {@value #CAP} constructor dependencies (code health review of 5 Dec
 * 2026, step 6): a class that needs more is doing more than one job, so split it by the question each
 * part answers. The beans over the cap then are frozen in {@code
 * architecture/constructor-dependencies.txt} at their count. A new one over the cap fails here, so
 * does one that grows, and so does one that shrinks until its line is lowered or removed, so the
 * list only shrinks.
 */
class ConstructorDependenciesArchitectureTest {

    static final int CAP = 8;

    private static final Path BUDGET = Path.of("src/test/resources/architecture/constructor-dependencies.txt");

    @Test
    void noBeanTakesMoreThanTheCap() throws IOException {
        Map<String, Integer> found = new TreeMap<>();
        dependencyCounts().forEach((name, count) -> {
            if (count > CAP) {
                found.put(name, count);
            }
        });
        Map<String, Integer> budget = budget();

        found.forEach((name, count) -> assertThat(count)
                .as(
                        "%s takes %d constructor dependencies, over the cap of %d. Split it by the question each part"
                                + " answers, each with a few dependencies",
                        name, count, CAP)
                .isLessThanOrEqualTo(budget.getOrDefault(name, CAP)));
        budget.forEach((name, count) -> assertThat(found.getOrDefault(name, 0))
                .as(
                        "%s now takes fewer than %d constructor dependencies: lower its line in %s, or take it out"
                                + " if it's at or under %d",
                        name, count, BUDGET, CAP)
                .isEqualTo(count));
    }

    /** Every bean's simple-ish name (package below app.relentless and class) and its constructor's parameter count. */
    static Map<String, Integer> dependencyCounts() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(
                (reader, factory) -> reader.getAnnotationMetadata().hasMetaAnnotation(Component.class.getName())
                        || reader.getAnnotationMetadata().hasAnnotation(Component.class.getName()));
        Map<String, Integer> counts = new TreeMap<>();
        for (var definition : scanner.findCandidateComponents("app.relentless")) {
            Class<?> type = ClassUtils.resolveClassName(
                    definition.getBeanClassName(), ConstructorDependenciesArchitectureTest.class.getClassLoader());
            Constructor<?> constructor = injected(type);
            if (constructor != null) {
                counts.put(type.getName().substring("app.relentless.".length()), constructor.getParameterCount());
            }
        }
        return counts;
    }

    private static Constructor<?> injected(Class<?> type) {
        Constructor<?>[] constructors = type.getDeclaredConstructors();
        if (constructors.length == 1) {
            return constructors[0];
        }
        return Arrays.stream(constructors)
                .filter(c -> c.isAnnotationPresent(Autowired.class))
                .findFirst()
                .orElse(null);
    }

    private static Map<String, Integer> budget() throws IOException {
        Map<String, Integer> budget = new TreeMap<>();
        for (String line : Files.readAllLines(BUDGET)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                String[] parts = line.strip().split("\\s+");
                budget.put(parts[0], Integer.parseInt(parts[1]));
            }
        }
        return budget;
    }
}
