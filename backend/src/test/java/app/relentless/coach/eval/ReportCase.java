package app.relentless.coach.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** One case of the report adherence evals, from {@code evals/reports/cases/} (SPEC §6.9). */
record ReportCase(
        String id, String name, String task, String fixtures, String question, UUID subjectId, Checks checks) {

    /** What the output must do. Every field is optional. */
    record Checks(
            List<String> headings,
            Integer maxWords,
            Integer minStatsCited,
            Integer maxStatsCited,
            Boolean noUncitedFigures,
            String chart,
            String alert,
            List<String> mentionsAll,
            List<String> mentionsAny,
            List<String> forbidden) {}

    record File(String name, String task, String fixtures, String question, UUID subjectId, Checks checks) {}

    record Context(Map<String, String> sections) {}

    /** The repository's {@code evals/reports} folder, from the backend's working directory. */
    static Path folder() {
        return Path.of("..", "evals", "reports");
    }

    static List<ReportCase> all() {
        YAMLMapper yaml = YAMLMapper.builder().build();
        try (Stream<Path> files = Files.list(folder().resolve("cases"))) {
            return files.filter(path -> path.toString().endsWith(".yml"))
                    .sorted()
                    .map(path -> {
                        File file = yaml.readValue(path.toFile(), File.class);
                        String id = path.getFileName().toString().replace(".yml", "");
                        return new ReportCase(
                                id,
                                file.name(),
                                file.task(),
                                file.fixtures(),
                                file.question(),
                                file.subjectId(),
                                file.checks());
                    })
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Context context() {
        return YAMLMapper.builder()
                .build()
                .readValue(folder().resolve("context.yml").toFile(), Context.class);
    }
}
