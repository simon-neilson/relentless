package app.relentless.support;

import com.anthropic.core.ObjectMappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Keeps recorded Claude responses honest (TEST-STRATEGY §4.3): what made each recording, and the
 * recorder that makes new ones.
 *
 * <p><b>Fingerprints.</b> Each recording root ({@code ai} and {@code coach}) has a {@code
 * recorded/fingerprints.json} listing, for every recording, a fingerprint of what produced it: the
 * model, the task's instructions (the first system block, which holds no personal context), the
 * tools and the output schema. Whenever a test replays a recording, the request it answers is
 * fingerprinted too. A recording whose fingerprint isn't listed was made from an older prompt, or
 * other tools: it still tests the plumbing, so it isn't a failure, but it's listed in {@code
 * target/recordings/staleness.md}, which CI shows as a warning.
 *
 * <p>{@code -Drecordings.fingerprint=update} writes the fingerprints of every recording the run
 * replayed into the index, without calling Claude: for a recording just made or reviewed by hand.
 *
 * <p><b>The recorder.</b> {@code -Drelentless.record=SomeIntegrationTest} (comma-separated simple
 * class names) sends the requests of those tests to the real API, with {@code ANTHROPIC_API_KEY}
 * (the test key, never prod's) and under the run cap, and writes each response over the recording
 * the test queued. Values passed as placeholders are put back as {@code {{name}}}. Read and scrub
 * every recording before committing it: it may hold ids or wording only that run produced.
 */
public final class Recordings {

    private static final ObjectMapper JSON = ObjectMappers.jsonMapper();
    private static final Path SOURCE = Path.of("src", "test", "resources");
    private static final Path REPORT = Path.of("target", "recordings", "staleness.md");

    /** Fingerprints seen in this run, by root, then recording. */
    private static final Map<String, Map<String, Set<String>>> SEEN = new ConcurrentHashMap<>();

    private static final Map<String, Map<String, List<String>>> INDEX = new ConcurrentHashMap<>();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(Recordings::finish, "recordings"));
    }

    private Recordings() {}

    /** Notes that {@code name} under {@code root} answered the request with this body. */
    public static void replayed(String root, String name, Object requestBody) {
        SEEN.computeIfAbsent(root, r -> new ConcurrentHashMap<>())
                .computeIfAbsent(name, n -> ConcurrentHashMap.newKeySet())
                .add(fingerprint(requestBody));
    }

    /** A recording was just made from this request: it's fresh by definition. */
    public static void recorded(String root, String name, Object requestBody) {
        replayed(root, name, requestBody);
    }

    /** What produced a response: model, instructions, tools and output schema, hashed. */
    public static String fingerprint(Object requestBody) {
        JsonNode body = JSON.valueToTree(requestBody);
        ObjectNode what = JSON.createObjectNode();
        what.set("model", body.path("model"));
        JsonNode system = body.path("system");
        what.set("instructions", system.isArray() ? system.path(0).path("text") : system);
        ArrayNode tools = what.putArray("tools");
        List<JsonNode> sorted = new ArrayList<>();
        body.path("tools").forEach(sorted::add);
        sorted.sort((a, b) -> a.path("name").asText().compareTo(b.path("name").asText()));
        sorted.forEach(tools::add);
        what.set("output", body.path("output_config").path("format"));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(JSON.writeValueAsString(what).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * True when the calling test is one {@code -Drelentless.record} names, so its recordings are made
     * live instead of replayed.
     */
    public static boolean recordingNow() {
        String targets = System.getProperty("relentless.record", "");
        if (targets.isBlank()) {
            return false;
        }
        Set<String> names = Arrays.stream(targets.split(","))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        boolean ours = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
                .walk(frames -> frames.anyMatch(f -> names.contains(simpleName(f.getDeclaringClass()))));
        if (ours) {
            String key = System.getenv("ANTHROPIC_API_KEY");
            if (key == null || key.isBlank()) {
                throw new IllegalStateException(
                        "relentless.record is set, but ANTHROPIC_API_KEY isn't. Use the test key (evals/README.md).");
            }
        }
        return ours;
    }

    private static String simpleName(Class<?> type) {
        Class<?> top = type;
        while (top.getEnclosingClass() != null) {
            top = top.getEnclosingClass();
        }
        return top.getSimpleName();
    }

    /** Writes a recorded response, as JSON, over the source file the replay reads. */
    public static void write(String root, String relativePath, String json) {
        Path file = SOURCE.resolve(root).resolve("recorded").resolve(relativePath);
        try {
            Files.createDirectories(file.getParent());
            JsonNode tree = JSON.readTree(json);
            Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(tree) + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Deletes a recording's earlier rounds before it's recorded again. */
    public static void clearFolder(String root, String folder) {
        Path dir = SOURCE.resolve(root).resolve("recorded").resolve(folder);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The recordings, in this run, whose fingerprint isn't one the index lists for them. */
    static Map<String, List<String>> stale() {
        Map<String, List<String>> stale = new TreeMap<>();
        SEEN.forEach((root, recordings) -> {
            Map<String, List<String>> index = index(root);
            List<String> names = new ArrayList<>();
            recordings.forEach((name, prints) -> {
                List<String> known = index.get(name);
                if (known == null || !known.containsAll(prints)) {
                    names.add(name + (known == null ? " (no fingerprint yet)" : ""));
                }
            });
            if (!names.isEmpty()) {
                names.sort(String::compareTo);
                stale.put(root, names);
            }
        });
        return stale;
    }

    private static Map<String, List<String>> index(String root) {
        return INDEX.computeIfAbsent(root, r -> {
            Path file = indexFile(r);
            Map<String, List<String>> index = new TreeMap<>();
            if (Files.exists(file)) {
                try {
                    JSON.readTree(file.toFile()).properties().forEach(e -> {
                        List<String> prints = new ArrayList<>();
                        e.getValue().forEach(p -> prints.add(p.asText()));
                        index.put(e.getKey(), prints);
                    });
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return index;
        });
    }

    private static Path indexFile(String root) {
        return SOURCE.resolve(root).resolve("recorded").resolve("fingerprints.json");
    }

    private static void finish() {
        if (SEEN.isEmpty()) {
            return;
        }
        try {
            if ("update".equals(System.getProperty("recordings.fingerprint"))) {
                update();
            }
            report();
        } catch (IOException | RuntimeException e) {
            System.err.println("Couldn't write the recordings report: " + e);
        }
    }

    private static void update() throws IOException {
        for (var root : SEEN.entrySet()) {
            Map<String, List<String>> index = new TreeMap<>(index(root.getKey()));
            root.getValue().forEach((name, prints) -> index.put(name, List.copyOf(new TreeSet<>(prints))));
            ObjectNode out = JSON.createObjectNode();
            index.forEach((name, prints) -> {
                ArrayNode list = out.putArray(name);
                prints.forEach(list::add);
            });
            Files.writeString(
                    indexFile(root.getKey()),
                    JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out) + "\n");
            INDEX.remove(root.getKey());
        }
    }

    private static void report() throws IOException {
        Map<String, List<String>> stale = stale();
        Files.createDirectories(REPORT.getParent());
        if (stale.isEmpty()) {
            Files.deleteIfExists(REPORT);
            return;
        }
        StringBuilder text = new StringBuilder("## Stale recordings\n\n")
                .append("These recordings were made from an older prompt, model, tools or output schema than the ")
                .append("requests they now answer. They still test the plumbing; re-record them when the prompt ")
                .append("change is evaluated (evals/README.md, \"Recordings\").\n\n");
        stale.forEach((root, names) -> names.forEach(name -> text.append("- `")
                .append(root)
                .append("/recorded/")
                .append(name)
                .append("`\n")));
        Files.writeString(REPORT, text.toString());
    }
}
