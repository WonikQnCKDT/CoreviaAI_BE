package org.wonik.coreviaai_be.domain.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.wonik.coreviaai_be.domain.project.repository.ProjectRepository;

import jakarta.servlet.http.Cookie;

/** FR-PRJ-18: PM 프로젝트 삭제(소프트 삭제)와 미완료 업무 가드. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectDeletionApiIntegrationTest extends ProjectApiTestSupport {

	private long projectId;
	private Cookie pmCookie;
	private Cookie developerCookie;

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void prepareProject() throws Exception {
		projectId = createProject(validCreateBody("DELETE-1"));
		pmCookie = loginAs(creator);
		developerCookie = loginAs(developer);
	}

	@Test
	void pm_deletes_project_and_it_disappears_from_lists_and_detail() throws Exception {
		mockMvc.perform(delete(PROJECTS + "/" + projectId).cookie(pmCookie)).andExpect(status().isOk());

		assertThat(readResponse(getAs(pmCookie, PROJECTS)).get("items").valueStream()
			.map(item -> item.get("id").asLong())
			.toList()).doesNotContain(projectId);
		assertThat(readResponse(getAs(pmCookie, PROJECTS + "?archived=true")).get("items").valueStream()
			.map(item -> item.get("id").asLong())
			.toList()).doesNotContain(projectId);
		getAs(pmCookie, PROJECTS + "/{id}", projectId).andExpect(status().isNotFound());
		assertThat(projectRepository.findById(projectId).orElseThrow().getDeletedAt()).isNotNull();
	}

	@Test
	void member_who_is_not_pm_cannot_delete_the_project() throws Exception {
		mockMvc.perform(delete(PROJECTS + "/" + projectId).cookie(developerCookie)).andExpect(status().isForbidden());
		assertThat(projectRepository.findById(projectId).orElseThrow().getDeletedAt()).isNull();
	}

	@Test
	void project_with_open_task_cannot_be_deleted_until_the_task_is_done() throws Exception {
		readResponse(postJson(PROJECTS + "/" + projectId + "/wbs/tasks", pmCookie, body("requestId", UUID.randomUUID().toString(),
			"name", "열린 업무",
			"startDate", "2026-12-01",
			"endDate", "2026-12-10")));

		mockMvc.perform(delete(PROJECTS + "/" + projectId).cookie(pmCookie)).andExpect(status().isConflict());
		assertThat(projectRepository.findById(projectId).orElseThrow().getDeletedAt()).isNull();

		jdbc.update("update wbs_tasks set status = 'DONE' where project_id = ?", projectId);
		mockMvc.perform(delete(PROJECTS + "/" + projectId).cookie(pmCookie)).andExpect(status().isOk());
		assertThat(projectRepository.findById(projectId).orElseThrow().getDeletedAt()).isNotNull();
	}
}
