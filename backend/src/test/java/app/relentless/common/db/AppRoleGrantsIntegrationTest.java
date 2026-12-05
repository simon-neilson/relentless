package app.relentless.common.db;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Least privilege for the app role (SPEC §9.3). Each table's grants are checked here against what
 * the app is meant to do with it, and a new table must give the app role nothing. Append-only tables, such as revisions, messages and the usage ledger,
 * must not be changeable.
 *
 * <p>A new table fails this test until it's listed below, with only the privileges the app uses.
 */
class AppRoleGrantsIntegrationTest extends IntegrationTest {

    private static final String APP_ROLE = "relentless_app";
    private static final List<String> PRIVILEGES =
            List.of("SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE", "REFERENCES", "TRIGGER");

    private static final Set<String> READ_APPEND = Set.of("SELECT", "INSERT");
    private static final Set<String> NO_DELETE = Set.of("SELECT", "INSERT", "UPDATE");
    private static final Set<String> FULL = Set.of("SELECT", "INSERT", "UPDATE", "DELETE");
    private static final Set<String> NO_UPDATE = Set.of("SELECT", "INSERT", "DELETE");

    /** Every table in the app schema, and what the app role may do with it. */
    private static final Map<String, Set<String>> EXPECTED = Map.ofEntries(
            entry("app_user", FULL),
            entry("invite", NO_DELETE),
            entry("refresh_token", NO_DELETE),
            entry("consent", NO_DELETE),
            entry("setting", FULL),
            entry("audit_event", READ_APPEND),
            entry("context_section", FULL),
            entry("context_section_version", READ_APPEND),
            // Copies of data keys are added and removed; only when one was last used changes (FR-KEY-03).
            entry("data_key_copy", NO_UPDATE),
            // A new device's request: approved, wrong codes counted, then collected (FR-KEY-05).
            entry("key_approval", FULL),
            entry("key_inbox", NO_UPDATE),
            entry("coverage_template", FULL),
            entry("coverage_state", FULL),
            entry("day", NO_DELETE),
            entry("changeset", NO_DELETE),
            entry("entity_revision", READ_APPEND),
            entry("measurement_type", NO_DELETE),
            entry("measurement_type_version", READ_APPEND),
            entry("food_entry", NO_DELETE),
            entry("activity_entry", NO_DELETE),
            entry("measurement", NO_DELETE),
            entry("body_photo", NO_DELETE),
            entry("body_photo_pending", NO_UPDATE),
            entry("body_photo_analysis", FULL),
            entry("override", NO_DELETE),
            entry("own_ai_attempt", NO_UPDATE),
            entry("own_ai_connection", FULL),
            entry("calendar_feed", FULL),
            entry("coming_up_item", FULL),
            entry("draft", FULL),
            entry("draft_item", FULL),
            entry("ai_task_setting", FULL),
            entry("conversation", NO_DELETE),
            entry("conversation_message", READ_APPEND),
            entry("usage_ledger", READ_APPEND),
            entry("estimate_reuse", READ_APPEND),
            entry("calc_profile", FULL),
            entry("food_item", FULL),
            entry("meal_template", FULL),
            entry("activity_item", FULL),
            entry("estimate_cache", FULL),
            entry("food_estimate", FULL),
            entry("muscle_group", FULL),
            entry("muscle", FULL),
            entry("exercise", FULL),
            entry("exercise_muscle", FULL),
            entry("exercise_merge", FULL),
            entry("exercise_merge_item", FULL),
            entry("exercise_duplicate_dismissal", FULL),
            entry("block", FULL),
            entry("block_interview", FULL),
            entry("session_template", FULL),
            entry("template_exercise", FULL),
            entry("workout_session", FULL),
            entry("workout_exercise", FULL),
            entry("set_entry", FULL),
            entry("workout_session_removed", NO_UPDATE),
            entry("personal_record", FULL),
            entry("import_job", FULL),
            entry("external_ref", FULL),
            entry("sleep_session", FULL),
            entry("hr_daily", FULL),
            entry("hr_sample", FULL),
            entry("hr_sample_day", FULL),
            entry("health_sync_state", FULL),
            entry("steps_by_hour", FULL),
            // Each day's figures: read, and written back once summed; only triggers mark or remove them.
            entry("day_summary", NO_DELETE),
            entry("device_day_hub", FULL),
            entry("coach_output", FULL),
            entry("context_proposal", FULL),
            entry("derived_target", FULL),
            entry("derived_target_version", READ_APPEND),
            entry("habit_tick", FULL),
            entry("goal_plan", FULL),
            entry("goal_milestone", FULL),
            entry("goal_pause", FULL),
            entry("today_layout", FULL),
            entry("metric_choice", FULL),
            entry("session_category", FULL),
            entry("session_type", FULL),
            entry("session_proposal", FULL),
            entry("custom_reminder", FULL),
            entry("source_connection", FULL),
            entry("session_total", FULL),
            entry("quiet_period", FULL),
            entry("interview", FULL),
            entry("context_upload", FULL),
            // Money (§4.25): records are soft-deleted and accounts and categories archived, so Undo can put
            // them back; a balance reading undone is removed, since it was never true (FR-MON-08).
            entry("money_settings", NO_DELETE),
            entry("money_account", NO_DELETE),
            entry("money_category", NO_DELETE),
            entry("money_transaction", NO_DELETE),
            entry("money_balance", FULL),
            // A bank file's draft is thrown away when discarded; a saved mapping is written over (FR-MON-06).
            entry("money_import", FULL),
            entry("money_file_mapping", NO_DELETE),
            // A categorising rule is the person's own setting, so removing one removes it (FR-MON-05).
            entry("money_rule", FULL),
            entry("money_budget", FULL),
            entry("money_budget_limit", FULL),
            entry("bank_feed_connection", NO_DELETE),
            entry("bank_feed_account", FULL),
            // The admin role: the app reads its own row; only the operator gives or takes it (FR-ADM-01).
            entry("admin_grant", Set.of("SELECT")),
            // Use counted per day (FR-ADM-05): added to, never deleted by the app.
            entry("usage_day", NO_DELETE),
            // Problems the apps and server meet (FR-ADM-15): counted up per day; the admin console's
            // database function removes them after 90 days, never the app role.
            entry("problem_report", NO_DELETE),
            // Something's off notes (FR-ADM-16) and first uses (FR-ADM-17): written once, gone with the account.
            entry("feedback_note", READ_APPEND),
            entry("first_use", READ_APPEND),
            // When the investigation task was last poked (FR-ADM-19): reached only through its functions.
            entry("investigation_poke", Set.of()),
            // Whose reports may be actioned without asking (FR-ADM-19): the operator's command only.
            entry("feedback_actioner", Set.of()),
            // Coach suggestions per figure (FR-TRD-10): written over in place; gone with the account.
            entry("working_suggestion", NO_DELETE),
            // Demo profiles (FR-ACC-12): shared by every demo account, kept by the app.
            entry("demo_profile", FULL),
            // Each app's minimum build (FR-ADM-20): not anyone's data; set and cleared from the console.
            entry("app_minimum_build", FULL),
            // The demo accounts' shared data key: made once, never changed.
            entry("demo_keyring", READ_APPEND),
            // Sharing with a manager (§4.26): the role is the operator's; the app changes only a
            // manager's name and title, by column grant (FR-SHR-01).
            entry("manager", Set.of("SELECT")),
            entry("manager_code", NO_DELETE),
            // A share ends by a stamp; its row and consent stay (FR-SHR-09).
            entry("share", NO_DELETE),
            entry("share_view", READ_APPEND),
            // Who joined with a code: written only by the database's own function (FR-SHR-10).
            entry("referral", Set.of("SELECT")),
            // The cold tier (D68): packs are written, marked and removed by the app; the days the
            // move ran are only added.
            entry("cold_pack", FULL),
            entry("cold_sweep_day", READ_APPEND),
            // What changed since (FR-SYNC-03): written only by the database's own triggers, so the
            // app reads the notes and the counter and never writes them.
            entry("sync_change", Set.of("SELECT")),
            entry("sync_counter", Set.of("SELECT")),
            // Flyway's own history: the app has no business with it.
            entry("flyway_schema_history", Set.of()));

    @Test
    void theAppRoleHasExactlyTheIntendedPrivilegesOnEveryTable() {
        Map<String, Set<String>> actual = new TreeMap<>();
        for (String table : ownerJdbc()
                .queryForList(
                        "select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace"
                                + " where n.nspname = 'app' and c.relkind in ('r', 'p')",
                        String.class)) {
            Set<String> granted = new TreeSet<>();
            for (String privilege : PRIVILEGES) {
                Boolean has = ownerJdbc()
                        .queryForObject(
                                "select has_table_privilege(?, ?, ?)",
                                Boolean.class,
                                APP_ROLE,
                                "app." + table,
                                privilege);
                if (Boolean.TRUE.equals(has)) {
                    granted.add(privilege);
                }
            }
            actual.put(table, granted);
        }

        Map<String, Set<String>> expected = new TreeMap<>();
        EXPECTED.forEach((table, privileges) -> expected.put(table, new TreeSet<>(privileges)));
        assertThat(actual).isEqualTo(expected);
    }

    /** A table a migration forgets to grant on is unreachable, not wide open. */
    @Test
    void aNewTableGivesTheAppRoleNothing() {
        JdbcTemplate owner = ownerJdbc();
        owner.execute("create table app.grants_probe (id int)");
        try {
            for (String privilege : PRIVILEGES) {
                assertThat(owner.queryForObject(
                                "select has_table_privilege(?, 'app.grants_probe', ?)",
                                Boolean.class,
                                APP_ROLE,
                                privilege))
                        .as(privilege)
                        .isFalse();
            }
        } finally {
            owner.execute("drop table app.grants_probe");
        }
    }

    @Test
    void everyTableButInvitesAndFlywaysHistoryHasRowLevelSecurity() {
        Map<String, Boolean> rowSecurity = new LinkedHashMap<>();
        ownerJdbc()
                .query(
                        "select c.relname, c.relrowsecurity from pg_class c"
                                + " join pg_namespace n on n.oid = c.relnamespace"
                                + " where n.nspname = 'app' and c.relkind in ('r', 'p') order by c.relname",
                        rs -> {
                            rowSecurity.put(rs.getString(1), rs.getBoolean(2));
                        });

        assertThat(rowSecurity).isNotEmpty();
        rowSecurity.forEach((table, enabled) -> {
            boolean exempt = table.equals("invite") || table.equals("flyway_schema_history");
            assertThat(enabled).as(table).isEqualTo(!exempt);
        });
    }
}
