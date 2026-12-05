package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class SourceNamesTest {

    private static final String YAML = """
            version: 1
            devices:
              - prefix: XY-1
                name: Example watch
              - prefix: XY-12
                name: Example ring
            apps:
              com.example.health: Example Health
            """;

    @Test
    void namesDevicesByTheLongestMatchingPrefix() {
        SourceNames names = names(YAML);

        assertThat(names.device("xy-100")).isEqualTo("Example watch");
        assertThat(names.device("XY-1234")).isEqualTo("Example ring");
        assertThat(names.device(" Other 9 ")).isEqualTo("Other 9");
        assertThat(names.device(" ")).isNull();
        assertThat(names.device(null)).isNull();
    }

    @Test
    void namesAppsByPackageElseShowsThePackage() {
        SourceNames names = names(YAML);

        assertThat(names.app("com.example.health")).isEqualTo("Example Health");
        assertThat(names.app("com.example.scales")).isEqualTo("com.example.scales");
        assertThat(names.app(null)).isNull();
    }

    @Test
    void callsASourceByItsDeviceElseItsApp() {
        SourceNames names = names(YAML);

        assertThat(names.of("XY-100", "com.example.health")).isEqualTo("Example watch");
        assertThat(names.of(null, "com.example.health")).isEqualTo("Example Health");
        assertThat(names.of(null, null)).isNull();
    }

    @Test
    void theShippedFileLoads() {
        SourceNames names = new SourceNames();

        assertThat(names.device("anything")).isEqualTo("anything");
    }

    @Test
    void aDeviceWithoutANameStopsStartUp() {
        assertThatThrownBy(() -> names("version: 1\ndevices:\n  - prefix: XY-1\n"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("has no name");
    }

    private static SourceNames names(String yaml) {
        return new SourceNames(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
