package app.relentless.support;

import app.relentless.auth.FakeAppleSignIn;
import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.auth.FakeMicrosoftIdTokens;
import app.relentless.auth.InviteService;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base for tests that run the whole app against a real Postgres 18 in Docker.
 *
 * <p>The database is set up by the same script as the local Docker database, so the app connects as
 * the restricted {@code relentless_app} role and row-level security applies exactly as on Neon.
 * Flyway migrates as {@code relentless_owner}. One container is shared by all test classes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({
    FakeGoogleIdTokens.Config.class,
    FakeAppleSignIn.Config.class,
    FakeMicrosoftIdTokens.Config.class,
    ResponsesMatchTheSpec.class
})
public abstract class IntegrationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18")
            .withUsername("postgres")
            .withPassword("postgres")
            .withDatabaseName("postgres")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("docker/postgres-init/01-roles.sql"),
                    "/docker-entrypoint-initdb.d/01-roles.sql");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    private InviteService invites;

    @Autowired
    private PasswordEncoder passwordEncoder;

    protected TestApi api;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", IntegrationTest::jdbcUrl);
        registry.add("spring.datasource.username", () -> "relentless_app");
        registry.add("spring.datasource.password", () -> "relentless_app");
        registry.add("spring.flyway.url", IntegrationTest::jdbcUrl);
        registry.add("spring.flyway.user", () -> "relentless_owner");
        registry.add("spring.flyway.password", () -> "relentless_owner");
    }

    @BeforeEach
    void setUpApi() {
        api = new TestApi(mvc, json, () -> invites.mint(Duration.ofDays(1)).code(), this::makeLegacy);
    }

    /** Turns a Google account into one made before Google sign-in: a password and no Google link. */
    private void makeLegacy(TestApi.TestUser user) {
        ownerJdbc()
                .update(
                        "update app.app_user set password_hash = ?, google_subject = null where id = ?",
                        passwordEncoder.encode(TestApi.PASSWORD),
                        user.id());
    }

    /**
     * A connection as the table owner, which bypasses row-level security. For setting up and checking
     * test data only.
     */
    protected static JdbcTemplate ownerJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(jdbcUrl(), "relentless_owner", "relentless_owner"));
    }

    protected static String jdbcUrl() {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/relentless";
    }
}
