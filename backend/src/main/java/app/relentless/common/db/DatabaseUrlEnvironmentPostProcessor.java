package app.relentless.common.db;

import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * Turns the two database URIs into Spring's JDBC settings.
 *
 * <p>The secrets hold libpq-style URIs ({@code postgres://user:password@host/db}). They arrive as
 * {@code DB_URL_APP} and {@code DB_URL_MIGRATOR}, which {@code application.yml} maps to the
 * properties below.
 *
 * <ul>
 *   <li>{@code relentless.database.app-url}: the restricted app role, used at runtime
 *       ({@code spring.datasource.*}).
 *   <li>{@code relentless.database.migrator-url}: the owner role, used only by Flyway
 *       ({@code spring.flyway.*}).
 * </ul>
 *
 * <p>The derived settings have the lowest precedence, so explicit {@code spring.datasource.*} or
 * {@code spring.flyway.*} settings (as the tests use) still win.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String APP_URL = "relentless.database.app-url";
    static final String MIGRATOR_URL = "relentless.database.migrator-url";
    static final String PROPERTY_SOURCE_NAME = "relentlessDatabaseUrls";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> properties = new HashMap<>();

        String appUrl = environment.getProperty(APP_URL);
        if (StringUtils.hasText(appUrl)) {
            PostgresUri app = parse(appUrl, APP_URL);
            properties.put("spring.datasource.url", app.jdbcUrl());
            properties.put("spring.datasource.username", app.username());
            properties.put("spring.datasource.password", app.password());
        }

        String migratorUrl = environment.getProperty(MIGRATOR_URL);
        if (StringUtils.hasText(migratorUrl)) {
            PostgresUri migrator = parse(migratorUrl, MIGRATOR_URL);
            properties.put("spring.flyway.url", migrator.jdbcUrl());
            properties.put("spring.flyway.user", migrator.username());
            properties.put("spring.flyway.password", migrator.password());
        }

        if (!properties.isEmpty()) {
            environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, properties));
        }
    }

    private static PostgresUri parse(String value, String property) {
        try {
            return PostgresUri.parse(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid " + property + ": " + e.getMessage(), e);
        }
    }

    /** Runs after application.yml and the profile files have been loaded. */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }
}
