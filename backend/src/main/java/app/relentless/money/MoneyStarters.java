package app.relentless.money;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The starter spending categories and the kinds of money account, read from {@code
 * money/spending-categories.yml} and {@code money/account-kinds.yml} and checked at startup (SPEC
 * FR-MON-02, FR-MON-04). Code knows only the four category kinds; every category and kind is data.
 */
@Component
public final class MoneyStarters {

    static final String CATEGORIES = "money/spending-categories.yml";
    static final String KINDS = "money/account-kinds.yml";
    static final String WORDS = "money/category-words.yml";
    private static final String KEY = "^[a-z][a-z0-9_]{0,39}$";

    /** Only spending counts toward spending figures (FR-MON-04). */
    public enum CategoryKind {
        SPENDING,
        INCOME,
        TRANSFER,
        SAVINGS
    }

    public record StarterCategory(
            String key,
            String name,
            CategoryKind kind,
            String icon,
            @Nullable String parent) {}

    public record AccountKind(String key, String name, boolean savings, boolean owed, boolean byHand) {}

    record CategoriesFile(int version, List<StarterCategory> categories) {}

    record KindsFile(int version, List<AccountKind> kinds) {}

    record WordsFile(int version, Map<String, List<String>> words) {}

    private final List<StarterCategory> categories;
    private final List<AccountKind> kinds;
    private final Map<String, List<String>> words;

    MoneyStarters() {
        this(new ClassPathResource(CATEGORIES), new ClassPathResource(KINDS), new ClassPathResource(WORDS));
    }

    MoneyStarters(Resource categoriesFile, Resource kindsFile, Resource wordsFile) {
        this.categories =
                checkCategories(read(categoriesFile, CategoriesFile.class).categories());
        this.kinds = checkKinds(read(kindsFile, KindsFile.class).kinds());
        this.words = checkWords(read(wordsFile, WordsFile.class).words(), categories);
    }

    public List<StarterCategory> categories() {
        return categories;
    }

    public List<AccountKind> kinds() {
        return kinds;
    }

    /** Each starter category's words, in lower case, by the starter's key (FR-MON-05). */
    public Map<String, List<String>> words() {
        return words;
    }

    public Optional<AccountKind> kind(String key) {
        return kinds.stream().filter(k -> k.key().equals(key)).findFirst();
    }

    private static List<StarterCategory> checkCategories(List<StarterCategory> list) {
        if (list == null || list.isEmpty()) {
            throw new IllegalStateException(CATEGORIES + " lists no categories");
        }
        Set<String> keys = new HashSet<>();
        for (StarterCategory c : list) {
            if (c.key() == null || !c.key().matches(KEY) || !keys.add(c.key())) {
                throw new IllegalStateException(CATEGORIES + ": a missing, bad or repeated key: " + c.key());
            }
            if (c.name() == null || c.name().isBlank() || c.kind() == null || c.icon() == null) {
                throw new IllegalStateException(CATEGORIES + ": " + c.key() + " needs a name, kind and icon");
            }
        }
        for (StarterCategory c : list) {
            if (c.parent() != null && !keys.contains(c.parent())) {
                throw new IllegalStateException(CATEGORIES + ": " + c.key() + " sits under an unknown " + c.parent());
            }
        }
        return List.copyOf(list);
    }

    private static List<AccountKind> checkKinds(List<AccountKind> list) {
        if (list == null || list.isEmpty()) {
            throw new IllegalStateException(KINDS + " lists no kinds");
        }
        Set<String> keys = new HashSet<>();
        for (AccountKind k : list) {
            if (k.key() == null || !k.key().matches(KEY) || !keys.add(k.key())) {
                throw new IllegalStateException(KINDS + ": a missing, bad or repeated key: " + k.key());
            }
            if (k.name() == null || k.name().isBlank()) {
                throw new IllegalStateException(KINDS + ": " + k.key() + " needs a name");
            }
        }
        return List.copyOf(list);
    }

    private static Map<String, List<String>> checkWords(
            Map<String, List<String>> map, List<StarterCategory> categories) {
        if (map == null) {
            throw new IllegalStateException(WORDS + " lists no words");
        }
        Set<String> keys = new HashSet<>();
        categories.forEach(c -> keys.add(c.key()));
        Map<String, List<String>> out = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, List<String>> e : map.entrySet()) {
            if (!keys.contains(e.getKey())) {
                throw new IllegalStateException(WORDS + ": words for an unknown category " + e.getKey());
            }
            List<String> list = new ArrayList<>();
            for (String w : e.getValue() == null ? List.<String>of() : e.getValue()) {
                String word = w == null ? "" : w.strip().toLowerCase(Locale.ROOT);
                if (word.isEmpty() || !seen.add(word)) {
                    throw new IllegalStateException(WORDS + ": a blank or repeated word under " + e.getKey());
                }
                list.add(word);
            }
            out.put(e.getKey(), List.copyOf(list));
        }
        return Map.copyOf(out);
    }

    private static <T> T read(Resource resource, Class<T> type) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder()
                    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                    .build()
                    .readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + resource.getDescription(), e);
        }
    }
}
