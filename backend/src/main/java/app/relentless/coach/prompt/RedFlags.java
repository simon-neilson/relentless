package app.relentless.coach.prompt;

import app.relentless.coach.tools.MedicalAlert;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Common warning signs that always get a prompt to seek care (FR-COACH-08), from the versioned
 * {@code coach/red-flags.yml}. A safety net under the coach's own judgement: what the user writes
 * is checked before Claude answers.
 */
@Component
public final class RedFlags {

    static final String RESOURCE = "coach/red-flags.yml";

    /** A warning sign found in what the user wrote. */
    public record Sign(String name, MedicalAlert.Level level, String careLine) {}

    record SignEntry(String name, MedicalAlert.Level level, List<String> patterns, String careLine) {}

    record FlagsFile(int version, Map<MedicalAlert.Level, String> careLines, List<SignEntry> signs) {}

    private record Matcher(SignEntry entry, List<Pattern> patterns) {}

    private final Map<MedicalAlert.Level, String> careLines = new EnumMap<>(MedicalAlert.Level.class);
    private final List<Matcher> matchers = new ArrayList<>();

    public RedFlags() {
        this(new ClassPathResource(RESOURCE));
    }

    RedFlags(Resource resource) {
        FlagsFile file = read(resource);
        for (MedicalAlert.Level level : MedicalAlert.Level.values()) {
            String line = file.careLines() == null ? null : file.careLines().get(level);
            if (line == null || line.isBlank()) {
                throw new IllegalStateException(RESOURCE + " needs a care line for " + level);
            }
            careLines.put(level, line.strip());
        }
        for (SignEntry sign : file.signs()) {
            if (sign.name() == null
                    || sign.level() == null
                    || sign.patterns() == null
                    || sign.patterns().isEmpty()) {
                throw new IllegalStateException("Every sign in " + RESOURCE + " needs a name, level and patterns");
            }
            matchers.add(new Matcher(
                    sign,
                    sign.patterns().stream()
                            .map(p -> Pattern.compile(
                                    "(?<![\\p{L}\\p{N}])" + Pattern.quote(normalise(p)) + "(?![\\p{L}\\p{N}])"))
                            .toList()));
        }
    }

    /** The standard words shown with an alert of this level. */
    public String careLine(MedicalAlert.Level level) {
        return careLines.get(level);
    }

    /** The warning signs the text mentions, most urgent first. */
    public List<Sign> scan(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalised = normalise(text);
        List<Sign> found = new ArrayList<>();
        for (Matcher matcher : matchers) {
            if (matcher.patterns().stream().anyMatch(p -> p.matcher(normalised).find())) {
                SignEntry entry = matcher.entry();
                String careLine = entry.careLine() == null || entry.careLine().isBlank()
                        ? careLines.get(entry.level())
                        : entry.careLine().strip();
                found.add(new Sign(entry.name(), entry.level(), careLine));
            }
        }
        found.sort((a, b) -> a.level().compareTo(b.level()));
        return found;
    }

    private static String normalise(String text) {
        return text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("\\s+", " ");
    }

    private static FlagsFile read(Resource resource) {
        YAMLMapper mapper = YAMLMapper.builder()
                .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                .build();
        try (InputStream in = resource.getInputStream()) {
            return mapper.readValue(in, FlagsFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
