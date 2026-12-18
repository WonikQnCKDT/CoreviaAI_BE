package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class RiskBaselineSchemaIntegrationTest {

    @Test
    void supportsVersionHistoryAndRejectsInvalidOrDuplicateApproval() throws Exception {
        try (var c = DriverManager.getConnection("jdbc:h2:mem:risk_baseline_schema;MODE=PostgreSQL", "sa", "");
             var st = c.createStatement()) {
            st.execute("CREATE TABLE projects (id BIGINT PRIMARY KEY)");
            st.execute("INSERT INTO projects (id) VALUES (1)");
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V95__create_risk_baseline.sql"))
                    .populate(c);
            String insert = "INSERT INTO risk_baseline (project_id, version, planned_end, task_count, "
                    + "assignee_count, milestone_count, approved_by, approved_at) VALUES ";
            st.executeUpdate(insert + "(1, 1, DATE '2026-12-18', 7, 4, 2, 11, CURRENT_TIMESTAMP)");
            st.executeUpdate(insert + "(1, 2, DATE '2026-12-21', 8, 4, 2, 11, CURRENT_TIMESTAMP)");
            assertThatThrownBy(() -> st.executeUpdate(insert
                    + "(1, 2, DATE '2026-12-21', 8, 4, 2, 11, CURRENT_TIMESTAMP)"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.executeUpdate(insert
                    + "(1, 3, DATE '2026-12-21', 0, 4, 2, 11, CURRENT_TIMESTAMP)"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.executeUpdate(insert
                    + "(99, 1, DATE '2026-12-21', 8, 4, 2, 11, CURRENT_TIMESTAMP)"))
                    .isInstanceOf(SQLException.class);
            try (var rs = st.executeQuery("SELECT version, task_count FROM risk_baseline ORDER BY version")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
                assertThat(rs.getInt(2)).isEqualTo(7);
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(2);
                assertThat(rs.getInt(2)).isEqualTo(8);
                assertThat(rs.next()).isFalse();
            }
        }
    }
}
