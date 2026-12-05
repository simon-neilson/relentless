package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every database function has one current definition, in a repeatable migration ({@code R__*.sql}),
 * so a change to one is an edit in place (backend README, "Database functions").
 */
class DatabaseFunctionsTest {

    static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /** Versioned migrations written before the rule. They're history: Flyway checks they never change. */
    private static final Set<String> BEFORE_THE_RULE = Set.of(
            "V202612011400__google_sign_in.sql",
            "V202612031100__admin_console_access.sql",
            "V202612031300__usage_ledger_function.sql",
            "V202612031400__admin_engagement_functions.sql",
            "V202612032000__admin_people_own_ai.sql",
            "V202612032213__apple_sign_in.sql",
            "V202612032340__accounts_to_seal.sql",
            "V202612040015__sharing_with_a_manager.sql",
            "V202612040030__demo_accounts.sql",
            "V202612040330__microsoft_sign_in.sql",
            "V202612040415__admin_leaves_out_demos.sql",
            "V202612041030__problem_reports.sql",
            "V202612041745__demo_manager.sql",
            "V202612051530__something_off_screenshot.sql",
            "V202612051630__cold_tier.sql",
            "V202612051700__investigation_poke.sql",
            "V202612051710__feedback_actioner.sql",
            "V202612051815__investigation_poke_outcome.sql",
            "V202612052030__share_scope.sql",
            "V2__enable_row_level_security.sql");

    private static final Pattern CREATE =
            Pattern.compile("(?im)^\\s*create\\s+(or\\s+replace\\s+)?function\\s+(?:app\\.)?([a-z_0-9]+)\\s*\\(");

    private static final Pattern OTHER_DDL =
            Pattern.compile("(?im)^\\s*(create|alter|drop)\\s+(?!or\\s+replace\\s+function)(?!function)[a-z ]*?"
                    + "\\b(table|policy|index|trigger|view|type|sequence|schema|extension)\\b");

    @Test
    void versionedMigrationsNeverRedefineAFunction() {
        for (Path file : versioned()) {
            if (BEFORE_THE_RULE.contains(file.getFileName().toString())) {
                continue;
            }
            Matcher m = CREATE.matcher(withoutComments(read(file)));
            while (m.find()) {
                assertThat(m.group(1))
                        .as("%s redefines %s: change it in its R__ file instead", file.getFileName(), m.group(2))
                        .isNull();
                assertThat(repeatableFunctions())
                        .as("%s creates %s, which must also be defined in an R__ file", file.getFileName(), m.group(2))
                        .contains(m.group(2));
            }
        }
    }

    @Test
    void repeatableMigrationsHoldFunctionsAlone() {
        assertThat(repeatable()).isNotEmpty();
        for (Path file : repeatable()) {
            String sql = withoutComments(read(file));
            Matcher m = CREATE.matcher(sql);
            while (m.find()) {
                assertThat(m.group(1))
                        .as("%s: %s must be create or replace, as the file runs again", file.getFileName(), m.group(2))
                        .isNotNull();
            }
            assertThat(OTHER_DDL.matcher(withoutBodies(sql)).find())
                    .as(
                            "%s holds functions and their grants only: tables, policies and the like go in versioned migrations",
                            file.getFileName())
                    .isFalse();
        }
    }

    @Test
    void eachFunctionIsDefinedOnce() {
        Set<String> seen = new TreeSet<>();
        for (Path file : repeatable()) {
            Matcher m = CREATE.matcher(withoutComments(read(file)));
            while (m.find()) {
                assertThat(seen.add(m.group(2)))
                        .as("%s is defined in more than one place", m.group(2))
                        .isTrue();
            }
        }
    }

    /** The names of the functions the repeatable migrations define. */
    static Set<String> repeatableFunctions() {
        Set<String> names = new TreeSet<>();
        for (Path file : repeatable()) {
            Matcher m = CREATE.matcher(withoutComments(read(file)));
            while (m.find()) {
                names.add(m.group(2));
            }
        }
        return names;
    }

    private static List<Path> versioned() {
        return migrations("V");
    }

    private static List<Path> repeatable() {
        return migrations("R__");
    }

    private static List<Path> migrations(String prefix) {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.filter(p -> p.getFileName().toString().startsWith(prefix))
                    .filter(p -> p.toString().endsWith(".sql"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String withoutComments(String sql) {
        return sql.replaceAll("(?m)--.*$", "");
    }

    private static String withoutBodies(String sql) {
        return sql.replaceAll("(?s)\\$([a-z_]*)\\$.*?\\$\\1\\$", "''");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
