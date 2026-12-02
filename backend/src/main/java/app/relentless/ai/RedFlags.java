package app.relentless.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Common warning signs that always get a prompt to seek care (FR-COACH-08, FR-COACH-09), from the
 * versioned {@code coach/red-flags.yml}. A safety net under the coach's own judgement: what the
 * user writes, to the coach or in Log, is checked before Claude answers.
 */
@Component
public final class RedFlags {

    static final String RESOURCE = "coach/red-flags.yml";

    /** What an alert says to do when the coach hasn't said it in its own words. */
    static final String ADVICE = "Please get this checked rather than waiting to see if it passes.";

    /** A warning sign found in what the user wrote. */
    public record Sign(String name, MedicalAlert.Level level, String careLine) {}

    /**
     * @param with when given, the sign is only found if one of these is mentioned too, such as a
     *     headache after a knock to the head
     * @param evenIfRuledOut found even where the words are ruled out ("I'm not suicidal"), for a
     *     sign whose prompt is worth showing either way
     */
    record SignEntry(
            String name,
            MedicalAlert.Level level,
            List<String> patterns,
            List<String> with,
            String careLine,
            Boolean evenIfRuledOut) {}

    record FlagsFile(int version, Map<MedicalAlert.Level, String> careLines, List<SignEntry> signs) {}

    private record Matcher(SignEntry entry, List<Pattern> patterns, List<Pattern> with) {}

    private static final String NOT_IN_A_WORD_BEFORE = "(?<![\\p{L}\\p{N}])";
    private static final String NOT_IN_A_WORD_AFTER = "(?![\\p{L}\\p{N}])";

    /** "No chest pain", "not dizzy" and "haven't vomited" don't count as the sign or the symptom. */
    private static final String NOT_RULED_OUT = "(?<!\\bno )(?<!\\bnot )(?<!\\bwithout )(?<!n't )";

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
            String unless = Boolean.TRUE.equals(sign.evenIfRuledOut()) ? "" : NOT_RULED_OUT;
            matchers.add(new Matcher(
                    sign,
                    sign.patterns().stream().map(p -> wholeWords(p, unless)).toList(),
                    sign.with() == null
                            ? List.of()
                            : sign.with().stream()
                                    .map(p -> wholeWords(p, NOT_RULED_OUT))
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
            if (mentions(matcher.patterns(), normalised)
                    && (matcher.with().isEmpty() || mentions(matcher.with(), normalised))) {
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

    /**
     * The prompt to seek care for the signs a scan found, or none if it found nothing: every sign
     * by name, at the level of the most urgent one and with its care line.
     */
    public Optional<MedicalAlert> alert(List<Sign> signs) {
        if (signs.isEmpty()) {
            return Optional.empty();
        }
        Sign first = signs.getFirst();
        return Optional.of(new MedicalAlert(first.level(), names(signs), ADVICE, first.careLine()));
    }

    /** The signs by name, as a sentence would list them. */
    public static String names(List<Sign> signs) {
        return signs.stream().map(Sign::name).collect(Collectors.joining(", "));
    }

    private static boolean mentions(List<Pattern> patterns, String normalised) {
        return patterns.stream().anyMatch(p -> p.matcher(normalised).find());
    }

    private static Pattern wholeWords(String phrase, String unless) {
        return Pattern.compile(NOT_IN_A_WORD_BEFORE + unless + Pattern.quote(normalise(phrase)) + NOT_IN_A_WORD_AFTER);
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
