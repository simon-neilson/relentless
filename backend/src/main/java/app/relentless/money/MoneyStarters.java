package app.relentless.money;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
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

    private final List<StarterCategory> categories;
    private final List<AccountKind> kinds;

    MoneyStarters() {
        this(new ClassPathResource(CATEGORIES), new ClassPathResource(KINDS));
    }

    MoneyStarters(Resource categoriesFile, Resource kindsFile) {
        this.categories =
                checkCategories(read(categoriesFile, CategoriesFile.class).categories());
        this.kinds = checkKinds(read(kindsFile, KindsFile.class).kinds());
    }

    public List<StarterCategory> categories() {
        return categories;
    }

    public List<AccountKind> kinds() {
        return kinds;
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
