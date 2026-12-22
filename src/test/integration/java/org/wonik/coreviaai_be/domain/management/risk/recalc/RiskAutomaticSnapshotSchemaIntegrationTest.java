package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class RiskAutomaticSnapshotSchemaIntegrationTest {

    @Test
    void migrationPreservesOldSnapshotsAndQueuesOnlyMissingLatestInputs() throws Exception {
        try (var connection = DriverManager.getConnection(
                "jdbc:h2:mem:risk_auto_snapshot_schema;MODE=PostgreSQL", "sa", "");
             var st = connection.createStatement()) {
            st.execute("CREATE TABLE projects (id BIGINT PRIMARY KEY)");
            st.execute("INSERT INTO projects (id) VALUES (1), (2)");
            new ResourceDatabasePopulator(
                    new ClassPathResource("db/migration/V79__create_risk_recalc_and_snapshot.sql"),
                    new ClassPathResource("db/migration/V96__add_risk_snapshot_analysis_period.sql"))
                    .populate(connection);

            String insert = """
                    INSERT INTO risk_snapshot (id, project_id, base_date, calculated_at, rule_version,
                        project_planned_end, project_expected_end, project_delay_days, task_count,
                        analysis_start_date, analysis_end_date, analysis_requested_by, analysis_input)
                    VALUES
                    """;
            String dates = "DATE '2026-12-09', CURRENT_TIMESTAMP, 'PDF01-2', DATE '2026-12-18', DATE '2026-12-18', 0, 1, ";
            st.execute(insert + "(10, 1, " + dates + "NULL, NULL, NULL, NULL),"
                    + "(20, 2, " + dates + "NULL, NULL, NULL, NULL),"
                    + "(11, 1, " + dates + "DATE '2026-12-10', DATE '2026-12-16', 7, CAST('{}' AS JSONB))");
            st.execute("INSERT INTO project_risk_latest VALUES (1, 10, CURRENT_TIMESTAMP), (2, 20, CURRENT_TIMESTAMP)");
            st.execute("INSERT INTO recalc_request (project_id, reason, requested_at, attempt_count) "
                    + "VALUES (2, 'INPUT_CHANGED', CURRENT_TIMESTAMP, 3)");
            new ResourceDatabasePopulator(
                    new ClassPathResource("db/migration/V107__enable_automatic_risk_simulation.sql")).populate(connection);

            st.execute(insert + "(12, 1, " + dates
                    + "DATE '2026-12-10', DATE '2026-12-16', NULL, CAST('{}' AS JSONB))");
            assertThatThrownBy(() -> st.execute(insert + "(13, 1, " + dates
                    + "NULL, NULL, NULL, CAST('{}' AS JSONB))")).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.execute(insert + "(14, 1, " + dates
                    + "DATE '2026-12-10', DATE '2026-12-16', 7, NULL)")).isInstanceOf(SQLException.class);
            try (var rows = st.executeQuery("SELECT project_id, reason, attempt_count FROM recalc_request ORDER BY project_id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
                assertThat(rows.getString(2)).isEqualTo("DAILY_BATCH");
                assertThat(rows.getInt(3)).isZero();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(2L);
                assertThat(rows.getString(2)).isEqualTo("INPUT_CHANGED");
                assertThat(rows.getInt(3)).isEqualTo(3);
                assertThat(rows.next()).isFalse();
            }
            try (var rows = st.executeQuery("SELECT id, analysis_requested_by, analysis_input FROM risk_snapshot WHERE project_id = 1 ORDER BY id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(10L);
                assertThat(rows.getObject(3)).isNull();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(11L);
                assertThat(rows.getLong(2)).isEqualTo(7L);
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(12L);
                assertThat(rows.getObject(2)).isNull();
                assertThat(rows.getObject(3)).isNotNull();
            }
        }
    }
}
