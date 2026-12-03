package app.relentless.keys;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.SealingBackfill;
import app.relentless.common.crypto.SealingBackfill.SealedColumn;
import app.relentless.support.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.AttributeMapping;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.persister.entity.EntityPersister;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Every column is classed as readable without the person's key or encrypted with it (SPEC
 * FR-KEY-01), in {@code keys/column-classes.txt}. A new column can't ship until it's classed.
 */
class ColumnClassesIntegrationTest extends IntegrationTest {

    /**
     * Health values not yet encrypted. Each slice that seals a group lowers this; it never rises,
     * so no new column can join them.
     */
    private static final int PENDING_AT_MOST = 197;

    private enum ColumnClass {
        READABLE,
        ENCRYPTED,
        SEALED,
        PENDING
    }

    @Autowired
    SealingBackfill sealing;

    @Autowired
    EntityManagerFactory factory;

    @Test
    void everyColumnIsClassed() throws IOException {
        Map<String, ColumnClass> classes = classes();
        Map<String, String> types = new TreeMap<>();
        ownerJdbc()
                .query(
                        "select table_name, column_name, data_type from information_schema.columns"
                                + " where table_schema = 'app' and table_name <> 'flyway_schema_history'",
                        row -> {
                            types.put(row.getString(1) + "." + row.getString(2), row.getString(3));
                        });

        Set<String> unlisted = new TreeSet<>(types.keySet());
        unlisted.removeAll(classes.keySet());
        Set<String> gone = new TreeSet<>(classes.keySet());
        gone.removeAll(types.keySet());
        assertThat(unlisted).as("columns to class in keys/column-classes.txt").isEmpty();
        assertThat(gone)
                .as("columns in keys/column-classes.txt that no longer exist")
                .isEmpty();
    }

    @Test
    void sealedColumnsAreEncryptedOnEveryWrite() throws IOException {
        Map<String, ColumnClass> classes = classes();
        Set<String> listed = classes.entrySet().stream()
                .filter(e -> e.getValue() == ColumnClass.SEALED)
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> marked =
                sealing.columns().stream().map(SealedColumn::name).collect(Collectors.toCollection(TreeSet::new));
        assertThat(marked).as("@Sealed fields").isEqualTo(listed);

        for (String column : listed) {
            String[] parts = column.split("\\.");
            String type = ownerJdbc()
                    .queryForObject(
                            "select data_type from information_schema.columns where table_schema = 'app'"
                                    + " and table_name = ? and column_name = ?",
                            String.class,
                            parts[0],
                            parts[1]);
            assertThat(type).as(column).isEqualTo("bytea");
        }
    }

    @Test
    void aSealedFieldIsNamedForTheColumnItIsStoredIn() {
        EntityPersister persister;
        SessionFactoryImplementor sessions = factory.unwrap(SessionFactoryImplementor.class);
        for (EntityType<?> entity : factory.getMetamodel().getEntities()) {
            persister = sessions.getMappingMetamodel().getEntityDescriptor(entity.getJavaType());
            for (Class<?> type = entity.getJavaType(); type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    Sealed sealed = field.getAnnotation(Sealed.class);
                    if (sealed == null) {
                        continue;
                    }
                    AttributeMapping mapping = persister.findAttributeMapping(field.getName());
                    BasicValuedModelPart part = (BasicValuedModelPart) mapping;
                    assertThat(part.getContainingTableExpression().replaceFirst("^app\\.", "") + "."
                                    + part.getSelectionExpression())
                            .as(type.getSimpleName() + "." + field.getName())
                            .isEqualTo(sealed.value());
                }
            }
        }
    }

    @Test
    void noNewHealthValueWaitsToBeEncrypted() throws IOException {
        long pending = classes().values().stream()
                .filter(c -> c == ColumnClass.PENDING)
                .count();
        assertThat(pending).as("PENDING columns").isLessThanOrEqualTo(PENDING_AT_MOST);
    }

    private static Map<String, ColumnClass> classes() throws IOException {
        Map<String, ColumnClass> classes = new TreeMap<>();
        try (InputStream in = ColumnClassesIntegrationTest.class.getResourceAsStream("/keys/column-classes.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                String trimmed = line.strip();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\s+");
                assertThat(classes.put(parts[0], ColumnClass.valueOf(parts[1])))
                        .as("listed twice: " + parts[0])
                        .isNull();
            }
        }
        return classes;
    }
}
