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
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;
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
}
