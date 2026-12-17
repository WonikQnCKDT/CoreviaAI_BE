package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class RiskScoreSchemaIntegrationTest {

    @Test
    void migrationPreservesHistoryAndEnforcesScorePairAndRange() throws Exception {
        // 별도의 임시 H2 DB. 실제 프로젝트 DB에는 접속하지 않는다.
        try (Connection c = DriverManager.getConnection("jdbc:h2:mem:risk_score_schema;MODE=PostgreSQL", "sa", "");
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE projects (id BIGINT PRIMARY KEY)");
            st.execute("INSERT INTO projects (id) VALUES (1)");
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V79__create_risk_recalc_and_snapshot.sql"))
                    .populate(c);
            st.execute("""
                    INSERT INTO risk_snapshot (id, project_id, base_date, calculated_at, rule_version,
                        project_planned_end, project_expected_end, project_delay_days, task_count)
                    VALUES (1, 1, DATE '2026-12-09', CURRENT_TIMESTAMP, 'PDF01-2',
                        DATE '2026-12-18', DATE '2026-12-21', 1, 7)
                    """);
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V94__add_risk_snapshot_score.sql"))
                    .populate(c);

            try (ResultSet rs = st.executeQuery("SELECT risk_score, score_basis FROM risk_snapshot WHERE id = 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBigDecimal(1)).isNull();
                assertThat(rs.getString(2)).isNull();
            }

            assertThatThrownBy(() -> st.executeUpdate("UPDATE risk_snapshot SET risk_score = 40 WHERE id = 1"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.executeUpdate("UPDATE risk_snapshot SET score_basis = '{}' FORMAT JSON WHERE id = 1"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.executeUpdate(
                    "UPDATE risk_snapshot SET risk_score = 101, score_basis = '{}' FORMAT JSON WHERE id = 1"))
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> st.executeUpdate(
                    "UPDATE risk_snapshot SET risk_score = -1, score_basis = '{}' FORMAT JSON WHERE id = 1"))
                    .isInstanceOf(SQLException.class);

            st.executeUpdate("UPDATE risk_snapshot SET risk_score = 39.807142857142857, "
                    + "score_basis = '{}' FORMAT JSON WHERE id = 1");
            try (ResultSet rs = st.executeQuery("SELECT risk_score FROM risk_snapshot WHERE id = 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBigDecimal(1)).isEqualByComparingTo(new BigDecimal("39.807142857142857"));
            }
            st.executeUpdate("UPDATE risk_snapshot SET risk_score = 0, score_basis = '{}' FORMAT JSON WHERE id = 1");
            try (ResultSet rs = st.executeQuery("SELECT risk_score FROM risk_snapshot WHERE id = 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBigDecimal(1)).isEqualByComparingTo(BigDecimal.ZERO);
            }
        }
    }
}
