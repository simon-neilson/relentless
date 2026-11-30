package app.relentless.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class DataSetMigrationsTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void aFileOfTheCurrentFormatIsTakenAsItIs() {
        var upgraded = new DataSetMigrations().upgrade(file(DataSetMigrations.CURRENT));

        assertThat(upgraded.migrated()).isFalse();
        assertThat(upgraded.from()).isEqualTo(DataSetMigrations.CURRENT);
    }

    @Test
    void anOlderFileIsBroughtUpToDateOneStepAtATime() {
        UnaryOperator<ObjectNode> renameNote = node -> {
            node.put("step1", true);
            return node;
        };
        UnaryOperator<ObjectNode> second = node -> {
            node.put("step2", node.path("step1").booleanValue());
            return node;
        };
        var migrations = new DataSetMigrations(3, Map.of(1, renameNote, 2, second));

        var upgraded = migrations.upgrade(file(1));

        assertThat(upgraded.migrated()).isTrue();
        assertThat(upgraded.from()).isEqualTo(1);
        assertThat(upgraded.node().get("formatVersion").intValue()).isEqualTo(3);
        assertThat(upgraded.node().get("step2").booleanValue()).isTrue();
    }

    @Test
    void newerOrForeignFilesAreTurnedAway() {
        var migrations = new DataSetMigrations();

        assertThatThrownBy(() -> migrations.upgrade(file(DataSetMigrations.CURRENT + 1)))
                .isInstanceOf(ErrorResponseException.class)
                .hasMessageContaining("400");
        ObjectNode foreign = file(1);
        foreign.put("kind", "something-else");
        assertThatThrownBy(() -> migrations.upgrade(foreign)).isInstanceOf(ErrorResponseException.class);
        assertThatThrownBy(() -> migrations.upgrade(json.createArrayNode())).isInstanceOf(ErrorResponseException.class);
    }

    private ObjectNode file(int version) {
        ObjectNode node = json.createObjectNode();
        node.put("kind", DataSetMigrations.KIND);
        node.put("formatVersion", version);
        return node;
    }
}
