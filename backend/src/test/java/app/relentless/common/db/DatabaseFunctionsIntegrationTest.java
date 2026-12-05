package app.relentless.common.db;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * Every function in the database is defined in a repeatable migration (backend README, "Database
 * functions"), so none is left with its only definition in a versioned one.
 */
class DatabaseFunctionsIntegrationTest extends IntegrationTest {

    @Test
    void everyFunctionHasItsDefinitionInARepeatableMigration() {
        var functions = ownerJdbc().queryForList("""
                        select p.proname
                        from pg_proc p
                                 join pg_namespace n on n.oid = p.pronamespace
                        where n.nspname = 'app'
                          and not exists (select 1 from pg_depend d
                                          where d.classid = 'pg_proc'::regclass and d.objid = p.oid and d.deptype = 'e')
                        """, String.class);

        assertThat(functions).isNotEmpty();
        assertThat(DatabaseFunctionsTest.repeatableFunctions())
                .as("functions with no definition in an R__ file")
                .containsAll(functions);
    }
}
