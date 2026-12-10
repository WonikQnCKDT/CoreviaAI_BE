package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
import org.wonik.coreviaai_be.domain.project.service.ProjectInactivityService;
import org.wonik.global.common.type.SystemRole;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectInactivityApiIntegrationTest extends ProjectApiTestSupport {

	private long projectId;
	private Cookie pmCookie;
	private Cookie developerCookie;

	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private ProjectInactivityService inactivityService;
	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void prepareProject() throws Exception {
		projectId = createProject(validCreateBody("INACTIVE-1"));
		pmCookie = loginAs(creator);
		developerCookie = loginAs(developer);
	}

	@Test
	void archived_project_is_read_only_and_pm_can_restore_it() throws Exception {
		final var project = projectRepository.findById(projectId).orElseThrow();
		project.archive(Instant.parse("2026-01-01T00:00:00Z"));
		projectRepository.saveAndFlush(project);

		postJson(PROJECTS + "/" + projectId + "/phases", pmCookie, body("name", "test"))
			.andExpect(status().isConflict());
		postJson(PROJECTS + "/" + projectId + "/inactivity/restore", developerCookie, body())
			.andExpect(status().isForbidden());
		postJson(PROJECTS + "/" + projectId + "/inactivity/restore", pmCookie, body())
			.andExpect(status().isOk());
		assertThat(projectRepository.findById(projectId).orElseThrow().getArchivedAt()).isNull();
	}

	@Test
	void archivedProjectIsHiddenUntilTheArchiveFilterIsOn() throws Exception {
		final var project = projectRepository.findById(projectId).orElseThrow();
		project.archive(Instant.parse("2026-01-01T00:00:00Z"));
		projectRepository.saveAndFlush(project);

		assertThat(readResponse(getAs(pmCookie, PROJECTS)).get("items").valueStream()
			.map(item -> item.get("id").asLong())
			.toList()).doesNotContain(projectId);
		assertThat(readResponse(getAs(pmCookie, PROJECTS + "?archived=true")).get("items").valueStream()
			.map(item -> item.get("id").asLong())
			.toList()).containsExactly(projectId);
	}

	@Test
	void pm_can_keep_project_active_and_repeated_keep_is_safe() throws Exception {
		final var project = projectRepository.findById(projectId).orElseThrow();
		project.markInactiveNotified(Instant.parse("2026-01-01T00:00:00Z"));
		projectRepository.saveAndFlush(project);

		postJson(PROJECTS + "/" + projectId + "/inactivity/keep", pmCookie, body())
			.andExpect(status().isOk());
		final var kept = projectRepository.findById(projectId).orElseThrow();
		assertThat(kept.getInactiveNotifiedAt()).isNull();
		assertThat(kept.getLastActivityAt()).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
	}

	@Test
	void expired_archived_project_is_purged_but_security_and_notification_histories_are_retained() throws Exception {
		final Instant archivedAt = Instant.parse("2025-10-01T00:00:00Z");
		jdbc.update("""
			INSERT INTO wbs_tasks (project_id, sort_order, name, start_date, end_date, progress, status, source,
				created_by, task_type, priority, version, created_at, updated_at)
			VALUES (?, 1, 'purged task', DATE '2026-12-01', DATE '2026-12-10', 0, 'TODO', 'MANUAL',
				?, 'TASK', 'MEDIUM', 0, ?, ?)
			""", projectId, creator.getId(), Instant.now(), Instant.now());
		final long taskId = jdbc.queryForObject("SELECT MAX(id) FROM wbs_tasks WHERE project_id = ? AND name = 'purged task'",
			Long.class, projectId);
		jdbc.update("INSERT INTO notifications (recipient_user_id, notification_type, project_id, target_type, target_id, message_key, channel, created_at) VALUES (?, 'PROJECT_INACTIVE', ?, 'PROJECT', ?, 'notification.project.inactive.preDelete', 'IN_APP', ?)",
			creator.getId(), projectId, projectId, Instant.parse("2026-11-01T00:00:00Z"));
		jdbc.update("UPDATE projects SET archived_at = ? WHERE id = ?", archivedAt, projectId);

		inactivityService.processInactiveProjects();

		assertThat(projectRepository.findById(projectId)).isEmpty();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wbs_tasks WHERE id = ?", Long.class, taskId)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action = 'PROJECT_DELETED' AND target_id = ?", Long.class, projectId)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE target_id = ? AND message_key = 'notification.project.inactive.preDelete' AND project_id IS NULL", Long.class, projectId)).isGreaterThanOrEqualTo(1L);
	}

	@Test
	void completed_project_is_excluded_from_automatic_purge() throws Exception {
		final long completedProjectId = createProject(validCreateBody("INACTIVE-DONE"));
		jdbc.update("UPDATE projects SET status = 'COMPLETED', archived_at = ? WHERE id = ?",
			Instant.parse("2025-10-01T00:00:00Z"), completedProjectId);

		inactivityService.processInactiveProjects();

		assertThat(projectRepository.findById(completedProjectId)).isPresent();
	}
}
