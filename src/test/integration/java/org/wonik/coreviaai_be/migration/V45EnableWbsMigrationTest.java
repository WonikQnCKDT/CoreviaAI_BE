package org.wonik.coreviaai_be.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class V45EnableWbsMigrationTest {
	@Test
	void enablesOnlyMissingWbsAndPreservesExistingFeatures() {
		var dataSource = new SingleConnectionDataSource(
			"jdbc:h2:mem:v45;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "sa", "", true);
		try {
			var jdbc = new JdbcTemplate(dataSource);
			jdbc.execute("CREATE TABLE project_features (project_id BIGINT NOT NULL, feature VARCHAR(30) NOT NULL, "
				+ "created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL, "
				+ "UNIQUE(project_id, feature))");
			jdbc.update("INSERT INTO project_features VALUES (1, 'KANBAN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
				+ "(1, 'BOARD', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
				+ "(2, 'KANBAN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
				+ "(2, 'WBS', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
				+ "(3, 'BOARD', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
			var migration = new ResourceDatabasePopulator(new ClassPathResource(
				"db/migration/V45__enable_wbs_for_existing_kanban_projects.sql"));
			migration.execute(dataSource);
			migration.execute(dataSource);
			assertThat(jdbc.queryForList("SELECT project_id FROM project_features WHERE feature = 'WBS' ORDER BY project_id",
				Long.class)).containsExactly(1L, 2L);
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_features", Integer.class)).isEqualTo(6);
		} finally {
			dataSource.destroy();
		}
	}
}
