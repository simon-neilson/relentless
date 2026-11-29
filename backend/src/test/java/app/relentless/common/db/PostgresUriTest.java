package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PostgresUriTest {

    @Test
    void convertsANeonPooledUri() {
        PostgresUri uri = PostgresUri.parse(
                "postgresql://relentless_app:s3cret@ep-quiet-sky-123456-pooler.ap-southeast-2.aws.neon.tech/relentless"
                        + "?sslmode=require&channel_binding=require");

        assertThat(uri.jdbcUrl())
                .isEqualTo("jdbc:postgresql://ep-quiet-sky-123456-pooler.ap-southeast-2.aws.neon.tech/relentless"
                        + "?sslmode=require&channelBinding=require");
        assertThat(uri.username()).isEqualTo("relentless_app");
        assertThat(uri.password()).isEqualTo("s3cret");
    }

    @Test
    void keepsThePortAndAcceptsThePostgresScheme() {
        PostgresUri uri = PostgresUri.parse("postgres://owner:pw@localhost:5432/relentless");

        assertThat(uri.jdbcUrl()).isEqualTo("jdbc:postgresql://localhost:5432/relentless");
    }

    @Test
    void decodesPercentEncodedCredentialsButKeepsPlusSigns() {
        PostgresUri uri = PostgresUri.parse("postgres://app%40x:p%3Aa%2Fs+s@db.example.com/relentless");

        assertThat(uri.username()).isEqualTo("app@x");
        assertThat(uri.password()).isEqualTo("p:a/s+s");
    }

    @Test
    void rejectsOtherSchemesWithoutRevealingTheUri() {
        assertThatThrownBy(() -> PostgresUri.parse("mysql://user:topsecret@host/db"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("topsecret");
    }

    @Test
    void rejectsMissingParts() {
        assertThatThrownBy(() -> PostgresUri.parse("postgres://host/db")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostgresUri.parse("postgres://u:p@host")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostgresUri.parse("postgres://u:topsecret@host/db with spaces"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("topsecret");
    }

    @Test
    void toStringHidesThePassword() {
        assertThat(PostgresUri.parse("postgres://u:topsecret@host/db").toString())
                .doesNotContain("topsecret");
    }
}
