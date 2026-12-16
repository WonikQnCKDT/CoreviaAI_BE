package org.wonik.coreviaai_be.domain.feature.meeting.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.aiserver.domain.meeting.api.MeetingSummaryGenerator;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.MeetingRepository;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;

/** FR-DOC-02 회의록 AI 정리 HTTP 경계 검증. aiserver 호출(MeetingSummaryGenerator)만 가짜로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MeetingAiDraftApiIntegrationTest extends ProjectApiTestSupport {

	private static final String TITLE = "주간 회의";
	private static final String TEXT = "회의 원문 본문";
	/** 2026-11-29T15:30Z는 Asia/Seoul 기준 2026-11-30 00:30이다. */
	private static final String HELD_AT = "2026-11-29T15:30:00Z";

	@MockitoBean
	private MeetingSummaryGenerator generator;

	@Autowired
	private MeetingRepository meetingRepository;

	private long projectId;
	private long projectWithoutMeetingId;
	private Cookie member;
	private Cookie nonMember;

	@BeforeEach
	void createProjects() throws Exception {
		final Map<String, Object> withMeeting = validCreateBody("AI-MEET-2026");
		withMeeting.put("features", List.of("WBS", "KANBAN", "DELIVERABLE", "MEETING"));
		projectId = createProject(withMeeting);
		projectWithoutMeetingId = createProject(validCreateBody("AI-NOMEET-2026"));
		member = loginAs(developer);
		nonMember = loginAs(outsider);
	}

	@Test
	void storesDraftOnlyInAiDraftsAndLeavesMeetingsUnchanged() throws Exception {
		when(generator.summarize(any())).thenReturn(new AiMeetingSummaryResult(
			"요약 본문", List.of("결정 A"),
			List.of(new AiMeetingActionItem("검토 자료 제출", developer.getId(), null)),
			List.of("담당자 확인 필요")));
		final long meetingsBefore = meetingRepository.count();

		final JsonNode response = readResponse(postJson(aiDraftUrl(projectId), member, validBody()));

		final long draftId = response.get("aiDraftId").asLong();
		assertThat(draftId).isPositive();
		assertThat(response.get("summary").asString()).isEqualTo("요약 본문");
		assertThat(response.get("decisions").size()).isEqualTo(1);
		assertThat(response.get("actionItems").get(0).get("assigneeUserId").asLong()).isEqualTo(developer.getId());
		assertThat(response.get("warnings").get(0).asString()).isEqualTo("담당자 확인 필요");
		assertThat(meetingRepository.count()).isEqualTo(meetingsBefore);
		assertThat(jdbcTemplate.queryForObject("select feature from ai_drafts where id = ?", String.class, draftId))
			.isEqualTo("MEETING_SUMMARY");
		assertThat(jdbcTemplate.queryForObject("select status from ai_drafts where id = ?", String.class, draftId))
			.isEqualTo("DRAFT");

		final ArgumentCaptor<AiMeetingSummaryRequest> captor = ArgumentCaptor.forClass(AiMeetingSummaryRequest.class);
		verify(generator).summarize(captor.capture());
		final AiMeetingSummaryRequest sent = captor.getValue();
		assertThat(sent.projectId()).isEqualTo(projectId);
		assertThat(sent.title()).isEqualTo(TITLE);
		assertThat(sent.heldDate()).isEqualTo(LocalDate.of(2026, 11, 30));
		assertThat(sent.meetingText()).isEqualTo(TEXT);
		assertThat(sent.members()).extracting(AiMeetingMember::userId).contains(developer.getId(), creator.getId());

		final var audits = auditLogs(AuditAction.AI_MEETING_SUMMARY_REQUESTED);
		assertThat(audits).hasSize(1);
		assertThat(audits.get(0).getDetails()).doesNotContain(TEXT);
	}

	@Test
	void nonMemberIsForbiddenBeforeAiCall() throws Exception {
		expectError(postJson(aiDraftUrl(projectId), nonMember, validBody()), ErrorCode.MEETING_WRITE_FORBIDDEN);
		verify(generator, never()).summarize(any());
	}

	@Test
	void projectWithoutMeetingFeatureIsRejectedBeforeAiCall() throws Exception {
		expectError(postJson(aiDraftUrl(projectWithoutMeetingId), member, validBody()), ErrorCode.FEATURE_DISABLED);
		verify(generator, never()).summarize(any());
	}

	@Test
	void rejectsBlankMeetingText() throws Exception {
		postJson(aiDraftUrl(projectId), member, body("title", TITLE, "heldAt", HELD_AT, "meetingText", " "))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false));
		verify(generator, never()).summarize(any());
	}

	@Test
	void aiFailureLeavesFailedDraftAndNoMeeting() throws Exception {
		when(generator.summarize(any())).thenThrow(new CustomException(ErrorCode.AI_GENERATION_FAILED));
		final long meetingsBefore = meetingRepository.count();

		expectError(postJson(aiDraftUrl(projectId), member, validBody()), ErrorCode.AI_GENERATION_FAILED);

		assertThat(jdbcTemplate.queryForObject(
			"select count(*) from ai_drafts where feature = 'MEETING_SUMMARY' and status = 'FAILED' and requested_by = ?",
			Integer.class, developer.getId())).isEqualTo(1);
		assertThat(meetingRepository.count()).isEqualTo(meetingsBefore);
	}

	@Test
	void requiresLogin() throws Exception {
		expectError(postJson(aiDraftUrl(projectId), null, validBody()), ErrorCode.UNAUTHORIZED);
	}

	private static String aiDraftUrl(final long id) {
		return PROJECTS + "/" + id + "/meetings/ai-draft";
	}

	private static Map<String, Object> validBody() {
		return body("title", TITLE, "heldAt", HELD_AT, "meetingText", TEXT);
	}
}
