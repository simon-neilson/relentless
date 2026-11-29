package app.relentless.context.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.io.ClassPathResource;

/**
 * The app's instructions for "Your coach", versioned in the repo under {@code context/prompts/}
 * (SPEC §6.3), and the helpers that mark what a person wrote or uploaded as data (FR-CTX-09, §6.7).
 *
 * <p>Every prompt starts with {@code base.md}: the rules no content can change.
 */
public final class Prompts {

    private static final String FOLDER = "context/prompts/";
    private static final Map<String, String> LOADED = new ConcurrentHashMap<>();

    private Prompts() {}

    /** The base rules, then the named job's own instructions. */
    public static String instructions(String name) {
        return LOADED.computeIfAbsent(
                name, n -> read("base.md").strip() + "\n\n" + read(n + ".md").strip());
    }

    /**
     * Wraps text a person wrote or uploaded in a tag, so it reads as data. Angle brackets inside are
     * escaped, so the text can't close the tag and pass itself off as instructions.
     */
    public static String data(String tag, String text) {
        return "<" + tag + ">\n" + escape(text.strip()) + "\n</" + tag + ">";
    }

    public static String escape(String text) {
        return text.replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String read(String file) {
        try (InputStream in = new ClassPathResource(FOLDER + file).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + FOLDER + file, e);
        }
    }
}
