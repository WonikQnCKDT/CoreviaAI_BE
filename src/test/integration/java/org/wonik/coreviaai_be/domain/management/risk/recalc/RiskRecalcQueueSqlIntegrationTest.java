package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * V79 재계산 큐 SQL을 실제 PostgreSQL에서 검증한다.
 * 큐는 ON CONFLICT와 FOR UPDATE SKIP LOCKED를 쓰므로 H2로는 검증할 수 없다.
 * 접속 정보가 없으면 건너뛴다. 실행하려면 RISK_RECALC_TEST_JDBC_URL, RISK_RECALC_TEST_USER,
 * RISK_RECALC_TEST_PASSWORD를 설정한다. 테스트 DB의 테이블을 매번 지우고 다시 만든다.
 */
@EnabledIfEnvironmentVariable(named = "RISK_RECALC_TEST_JDBC_URL", matches = ".+")
class RiskRecalcQueueSqlIntegrationTest {

	private static final String CLAIM_SQL = """
		select id, project_id, requested_at from recalc_request
		where attempt_count < ?
		order by attempt_count, requested_at, id
		limit 1
		for update skip locked
		""";

	private static final String UPSERT_SQL = """
		insert into recalc_request (project_id, reason, requested_at, attempt_count, last_failed_at)
		values (?, ?, ?, 0, null)
		on conflict (project_id) do update
		set reason = excluded.reason,
		    requested_at = excluded.requested_at,
		    attempt_count = 0,
		    last_failed_at = null
		""";

	private static String url() {
		return System.getenv("RISK_RECALC_TEST_JDBC_URL");
	}

	private static Connection open() throws Exception {
		return DriverManager.getConnection(url(), System.getenv("RISK_RECALC_TEST_USER"),
			System.getenv("RISK_RECALC_TEST_PASSWORD"));
	}

	@BeforeEach
	void resetSchema() throws Exception {
		try (Connection c = open(); Statement st = c.createStatement()) {
			for (String table : new String[] {"project_risk_latest", "person_load_result", "task_risk_result",
				"risk_snapshot", "recalc_request", "projects"}) {
				st.execute("DROP TABLE IF EXISTS " + table + " CASCADE");
			}
			st.execute("CREATE TABLE projects (id BIGINT PRIMARY KEY)");
			st.execute("INSERT INTO projects (id) VALUES (1), (2), (3)");
		}
		try (Connection c = open()) {
			new ResourceDatabasePopulator(new ClassPathResource("db/migration/V79__create_risk_recalc_and_snapshot.sql"))
				.populate(c);
		}
	}

	@Test
	void 같은_프로젝트를_두_번_넣으면_한_줄이고_사유와_시각이_최신으로_바뀐다() throws Exception {
		Instant second = Instant.parse("2026-12-10T03:00:00Z");
		try (Connection c = open()) {
			upsert(c, 1L, "DAILY_BATCH", Instant.parse("2026-12-10T00:01:00Z"));
			upsert(c, 1L, "INPUT_CHANGED", second);
			try (PreparedStatement ps = c.prepareStatement(
				"select count(*), max(reason), max(requested_at) from recalc_request where project_id = 1");
				ResultSet rs = ps.executeQuery()) {
				rs.next();
				assertThat(rs.getInt(1)).isEqualTo(1);
				assertThat(rs.getString(2)).isEqualTo("INPUT_CHANGED");
				assertThat(rs.getTimestamp(3).toInstant()).isEqualTo(second);
			}
		}
	}

	@Test
	void 실패_횟수가_있던_항목도_다시_넣으면_횟수가_0으로_돌아간다() throws Exception {
		try (Connection c = open()) {
			upsert(c, 1L, "DAILY_BATCH", Instant.parse("2026-12-10T00:01:00Z"));
			try (PreparedStatement ps = c.prepareStatement(
				"update recalc_request set attempt_count = 5, last_failed_at = now() where project_id = 1")) {
				ps.executeUpdate();
			}
			upsert(c, 1L, "INPUT_CHANGED", Instant.parse("2026-12-10T02:00:00Z"));
			try (PreparedStatement ps = c.prepareStatement(
				"select attempt_count, last_failed_at from recalc_request where project_id = 1");
				ResultSet rs = ps.executeQuery()) {
				rs.next();
				assertThat(rs.getInt(1)).isZero();
				assertThat(rs.getTimestamp(2)).isNull();
			}
		}
	}

	@Test
	void 잠긴_행은_건너뛰고_다음_대기_항목을_잡는다() throws Exception {
		try (Connection writer = open()) {
			upsert(writer, 1L, "DAILY_BATCH", Instant.parse("2026-12-10T00:01:00Z"));
			upsert(writer, 2L, "DAILY_BATCH", Instant.parse("2026-12-10T00:02:00Z"));
		}
		try (Connection first = open(); Connection second = open()) {
			first.setAutoCommit(false);
			second.setAutoCommit(false);
			long firstClaim = claimProject(first);
			long secondClaim = claimProject(second);
			first.rollback();
			second.rollback();

			assertThat(firstClaim).isEqualTo(1L);
			assertThat(secondClaim).isEqualTo(2L);
		}
	}

	@Test
	void 실패_횟수가_한도에_닿은_항목은_잡히지_않는다() throws Exception {
		try (Connection c = open()) {
			upsert(c, 1L, "DAILY_BATCH", Instant.parse("2026-12-10T00:01:00Z"));
			try (PreparedStatement ps = c.prepareStatement("update recalc_request set attempt_count = 5")) {
				ps.executeUpdate();
			}
			c.setAutoCommit(false);
			assertThat(claimProject(c)).isEqualTo(-1L);
			c.rollback();
		}
	}

	@Test
	void 처리_중_다시_요청되면_이전_처리는_새_요청을_지우지_않는다() throws Exception {
		Instant claimedAt = Instant.parse("2026-12-10T00:01:00Z");
		Instant reRequestedAt = Instant.parse("2026-12-10T00:05:00Z");
		try (Connection c = open()) {
			upsert(c, 3L, "DAILY_BATCH", claimedAt);
			long id = idOf(c, 3L);
			upsert(c, 3L, "INPUT_CHANGED", reRequestedAt);

			assertThat(deleteClaimed(c, id, claimedAt)).isZero();
			assertThat(countOf(c, 3L)).isEqualTo(1);
		}
	}

	@Test
	void 처리가_끝난_요청은_지운다() throws Exception {
		Instant at = Instant.parse("2026-12-10T00:01:00Z");
		try (Connection c = open()) {
			upsert(c, 2L, "DAILY_BATCH", at);
			long id = idOf(c, 2L);

			assertThat(deleteClaimed(c, id, at)).isEqualTo(1);
			assertThat(countOf(c, 2L)).isZero();
		}
	}

	private static void upsert(Connection c, long projectId, String reason, Instant at) throws Exception {
		try (PreparedStatement ps = c.prepareStatement(UPSERT_SQL)) {
			ps.setLong(1, projectId);
			ps.setString(2, reason);
			ps.setTimestamp(3, Timestamp.from(at));
			ps.executeUpdate();
		}
	}

	private static long claimProject(Connection c) throws Exception {
		try (PreparedStatement ps = c.prepareStatement(CLAIM_SQL)) {
			ps.setInt(1, 5);
			try (ResultSet rs = ps.executeQuery()) {
				return rs.next() ? rs.getLong("project_id") : -1L;
			}
		}
	}

	private static long idOf(Connection c, long projectId) throws Exception {
		try (PreparedStatement ps = c.prepareStatement("select id from recalc_request where project_id = ?")) {
			ps.setLong(1, projectId);
			try (ResultSet rs = ps.executeQuery()) {
				rs.next();
				return rs.getLong(1);
			}
		}
	}

	private static int deleteClaimed(Connection c, long id, Instant requestedAt) throws Exception {
		try (PreparedStatement ps = c.prepareStatement(
			"delete from recalc_request where id = ? and requested_at = ?")) {
			ps.setLong(1, id);
			ps.setTimestamp(2, Timestamp.from(requestedAt));
			return ps.executeUpdate();
		}
	}

	private static int countOf(Connection c, long projectId) throws Exception {
		try (PreparedStatement ps = c.prepareStatement("select count(*) from recalc_request where project_id = ?")) {
			ps.setLong(1, projectId);
			try (ResultSet rs = ps.executeQuery()) {
				rs.next();
				return rs.getInt(1);
			}
		}
	}
}
