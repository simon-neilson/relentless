package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {

    private final DatabaseUrlEnvironmentPostProcessor processor = new DatabaseUrlEnvironmentPostProcessor();

    @Test
    void mapsTheAppUrlToTheDataSourceAndTheMigratorUrlToFlyway() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("relentless.database.app-url", "postgres://app:app-pw@pooler.example.com/relentless")
                .withProperty(
                        "relentless.database.migrator-url", "postgres://owner:owner-pw@direct.example.com/relentless");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://pooler.example.com/relentless");
        assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("app");
        assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("app-pw");
        assertThat(environment.getProperty("spring.flyway.url"))
                .isEqualTo("jdbc:postgresql://direct.example.com/relentless");
        assertThat(environment.getProperty("spring.flyway.user")).isEqualTo("owner");
        assertThat(environment.getProperty("spring.flyway.password")).isEqualTo("owner-pw");
    }

    @Test
    void explicitSpringSettingsWin() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("relentless.database.app-url", "postgres://app:pw@pooler.example.com/relentless")
                .withProperty("spring.datasource.url", "jdbc:postgresql://explicit/relentless");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://explicit/relentless");
    }

    @Test
    void doesNothingWhenTheUrlsAreNotSet() {
        MockEnvironment environment = new MockEnvironment().withProperty("relentless.database.app-url", "");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.containsProperty("spring.datasource.url")).isFalse();
        assertThat(environment.containsProperty("spring.flyway.url")).isFalse();
    }

    @Test
    void failsFastOnAMalformedUrlWithoutRevealingIt() {
        MockEnvironment environment =
                new MockEnvironment().withProperty("relentless.database.app-url", "jdbc:postgresql://u:topsecret@h/db");

        assertThatThrownBy(() -> processor.postProcessEnvironment(environment, new SpringApplication()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("relentless.database.app-url")
                .hasMessageNotContaining("topsecret");
    }
}
