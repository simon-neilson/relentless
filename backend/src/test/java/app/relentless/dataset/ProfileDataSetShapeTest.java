package app.relentless.dataset;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.interview.InterviewState;
import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * Guards the data set format. Any change to {@link ProfileDataSet}, to a type inside it or to the
 * interview state it carries changes the outline below, and this fails until the format version is
 * raised with a migration step (see {@link DataSetMigrations}). Then save the new outline as
 * {@code dataset/format-N.shape.txt} and a sample file as {@code dataset/format-N.json}.
 */
class ProfileDataSetShapeTest {

    @Test
    void theFormatMatchesItsRecordedShape() throws IOException {
        String file = "dataset/format-" + DataSetMigrations.CURRENT + ".shape.txt";
        ClassPathResource recorded = new ClassPathResource(file);
        String actual = outline();

        assertThat(recorded.exists())
                .as("no %s. If you raised the format version, save this outline there:%n%s", file, actual)
                .isTrue();
        assertThat(actual)
                .as(
                        "The data set's shape changed. Raise DataSetMigrations.CURRENT, add a step for files of the"
                                + " old format, and record the new outline and a sample. The outline is now:%n%s",
                        actual)
                .isEqualTo(recorded.getContentAsString(StandardCharsets.UTF_8).strip());
    }

    @Test
    void everyFormatHasASample() {
        for (int version = 1; version <= DataSetMigrations.CURRENT; version++) {
            assertThat(new ClassPathResource("dataset/format-" + version + ".json").exists())
                    .as("dataset/format-%d.json", version)
                    .isTrue();
        }
    }

    /** One line per field, then one per enum with its values, in the order they're met. */
    static String outline() {
        Set<String> lines = new LinkedHashSet<>();
        Deque<Class<?>> todo = new ArrayDeque<>(List.of(ProfileDataSet.class));
        Set<Class<?>> seen = new LinkedHashSet<>();
        while (!todo.isEmpty()) {
            Class<?> type = todo.removeFirst();
            if (!seen.add(type)) {
                continue;
            }
            if (type.isEnum()) {
                lines.add(name(type) + " = "
                        + Arrays.stream(type.getEnumConstants())
                                .map(Object::toString)
                                .collect(Collectors.joining(", ")));
                continue;
            }
            if (!type.isRecord()) {
                continue;
            }
            for (RecordComponent component : type.getRecordComponents()) {
                Type generic = component.getGenericType();
                // The interview state travels as a plain JSON object, but its shape is part of the format.
                if (type == ProfileDataSet.DataSetInterview.class
                        && component.getName().equals("state")) {
                    generic = InterviewState.class;
                }
                lines.add(name(type) + "." + component.getName() + ": " + describe(generic, todo));
            }
        }
        return String.join("\n", lines);
    }

    private static String describe(Type type, Deque<Class<?>> todo) {
        if (type instanceof ParameterizedType parameterized) {
            Class<?> raw = (Class<?>) parameterized.getRawType();
            Type[] args = parameterized.getActualTypeArguments();
            if (List.class.isAssignableFrom(raw)) {
                return "List<" + describe(args[0], todo) + ">";
            }
            if (Map.class.isAssignableFrom(raw)) {
                return "Map<" + describe(args[0], todo) + ", " + describe(args[1], todo) + ">";
            }
            return raw.getSimpleName();
        }
        Class<?> raw = (Class<?>) type;
        if (raw.isRecord() || raw.isEnum()) {
            todo.addLast(raw);
        }
        return name(raw);
    }

    private static String name(Class<?> type) {
        return type.getEnclosingClass() == null
                ? type.getSimpleName()
                : type.getEnclosingClass().getSimpleName() + "." + type.getSimpleName();
    }
}
