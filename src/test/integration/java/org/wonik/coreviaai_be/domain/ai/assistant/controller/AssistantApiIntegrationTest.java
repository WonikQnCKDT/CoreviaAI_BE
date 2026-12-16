package org.wonik.coreviaai_be.domain.ai.assistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerRequest;
import org.wonik.aiserver.domain.answer.api.AiKbAnswerResult;
import org.wonik.aiserver.domain.answer.api.AiKbDocument;
import org.wonik.aiserver.domain.answer.api.KbAnswerGenerator;
import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.AdditionalRole;
import org.wonik.global.common.type.SystemRole;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.entity.UserAdditionalRoleAssignment;
import org.wonik.global.user.repository.UserAdditionalRoleRepository;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 챗봇 단건 질문(POST /api/ai/assistant)이 승인된 지식 허브 문서만 근거로 쓰는지 검증한다. aiserver 호출만 가짜로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantApiIntegrationTest extends ProjectApiTestSupport {

	private static final String ASSISTANT = "/api/ai/assistant";
	private static final String MY_REGISTRATIONS = "/api/me/knowledge-hub/registrations";
	private static final String HUB_REGISTRATIONS = "/api/knowledge-hub/registrations";
	private static final String NOTES = "/api/me/notes";
	private static final String QUESTION = "배포 일정은 언제야?";

	@MockitoBean
	private KbAnswerGenerator generator;

	@Autowired
	private UserAdditionalRoleRepository additionalRoleRepository;

	private User hubAdmin;

	@Test
	@DisplayName("승인된 지식 허브 문서를 근거로 답하고, 근거 정보와 AI 초안 표시를 함께 돌려준다")
	void answersFromApprovedDocumentWithSourceAndAiDraftFlag() throws Exception {
		final Cookie devCookie = loginAs(developer);
		final long registrationId = requestAndApprove(devCookie,
			noteId(devCookie, "릴리스 규칙", "정기 배포는 매주 목요일이다."));
		when(generator.answer(any())).thenAnswer(call -> {
			final AiKbAnswerRequest sent = call.getArgument(0);
			return new AiKbAnswerResult(true, "정기 배포는 매주 목요일입니다.",
				List.of(sent.documents().get(0).documentId()));
		});

		final JsonNode response = readResponse(postJson(ASSISTANT, loginAs(outsider), body("question", QUESTION)));

		assertThat(response.get("mode").asString()).isEqualTo("KB_ANSWER");
		assertThat(response.get("found").asBoolean()).isTrue();
		assertThat(response.get("answer").asString()).isEqualTo("정기 배포는 매주 목요일입니다.");
		assertThat(response.get("aiGenerated").asBoolean()).isTrue();
		assertThat(response.get("sources").size()).isEqualTo(1);
		final JsonNode source = response.get("sources").get(0);
		assertThat(source.get("registrationId").asLong()).isEqualTo(registrationId);
		assertThat(source.get("versionNo").asInt()).isEqualTo(1);
		assertThat(source.get("title").asString()).isEqualTo("릴리스 규칙");
		assertThat(source.has("content")).isFalse();

		final ArgumentCaptor<AiKbAnswerRequest> captor = ArgumentCaptor.forClass(AiKbAnswerRequest.class);
		verify(generator).answer(captor.capture());
		assertThat(captor.getValue().question()).isEqualTo(QUESTION);
		assertThat(captor.getValue().documents()).extracting(AiKbDocument::documentId)
			.containsExactly(registrationId);

		final var audits = auditLogs(AuditAction.AI_KB_QA_REQUESTED);
		assertThat(audits).hasSize(1);
		assertThat(audits.get(0).getActorUserId()).isEqualTo(outsider.getId());
		assertThat(audits.get(0).getDetails()).contains("\"outcome\":\"ANSWERED\"").doesNotContain("배포 일정");
	}

	@Test
	@DisplayName("근거가 될 문서가 없으면 AI를 부르지 않고 '관련 문서 없음'으로 답한다")
	void returnsNoDocumentMessageWithoutCallingAi() throws Exception {
		final JsonNode response = readResponse(
			postJson(ASSISTANT, loginAs(outsider), body("question", "존재하지않는주제 알려줘")));

		assertThat(response.get("mode").asString()).isEqualTo("NO_EVIDENCE");
		assertThat(response.get("found").asBoolean()).isFalse();
		assertThat(response.get("answer").asString()).isEqualTo("관련 문서 없음");
		assertThat(response.get("aiGenerated").asBoolean()).isFalse();
		assertThat(response.get("sources").isEmpty()).isTrue();
		verify(generator, never()).answer(any());
		assertThat(auditLogs(AuditAction.AI_KB_QA_REQUESTED)).hasSize(1);
	}

	@Test
	@DisplayName("승인 대기 중이거나 공개가 거둬진 문서는 근거로 쓰지 않는다")
	void doesNotUsePendingOrRevokedDocuments() throws Exception {
		final Cookie devCookie = loginAs(developer);
		createdResponse(postJson(MY_REGISTRATIONS, devCookie,
			body("noteId", noteId(devCookie, "대기 문서", "대기전용키워드 본문"))));
		final long revokedId = requestAndApprove(devCookie, noteId(devCookie, "취소 문서", "취소전용키워드 본문"));
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/revoke", revokedId));

		final JsonNode pending = readResponse(postJson(ASSISTANT, loginAs(outsider), body("question", "대기전용키워드")));
		final JsonNode revoked = readResponse(postJson(ASSISTANT, loginAs(outsider), body("question", "취소전용키워드")));

		assertThat(pending.get("found").asBoolean()).isFalse();
		assertThat(revoked.get("found").asBoolean()).isFalse();
		verify(generator, never()).answer(any());
	}

	@Test
	@DisplayName("AI 호출이 실패하면 오류를 그대로 돌려주고 감사 로그에 실패 사유를 남긴다")
	void aiFailureIsReturnedAndAudited() throws Exception {
		final Cookie devCookie = loginAs(developer);
		requestAndApprove(devCookie, noteId(devCookie, "릴리스 규칙", "정기 배포는 매주 목요일이다."));
		when(generator.answer(any())).thenThrow(new CustomException(ErrorCode.AI_GENERATION_FAILED));

		expectError(postJson(ASSISTANT, loginAs(outsider), body("question", QUESTION)), ErrorCode.AI_GENERATION_FAILED);

		final var audits = auditLogs(AuditAction.AI_KB_QA_REQUESTED);
		assertThat(audits).hasSize(1);
		assertThat(audits.get(0).getDetails()).contains("\"outcome\":\"AI_GENERATION_FAILED\"");
	}

	@Test
	@DisplayName("질문이 비었거나 500자를 넘으면 400으로 거절하고 AI를 부르지 않는다")
	void rejectsBlankOrTooLongQuestion() throws Exception {
		final Cookie cookie = loginAs(outsider);

		postJson(ASSISTANT, cookie, body("question", " ")).andExpect(status().isBadRequest());
		postJson(ASSISTANT, cookie, body("question", "가".repeat(501))).andExpect(status().isBadRequest());

		verify(generator, never()).answer(any());
	}

	@Test
	@DisplayName("로그인하지 않으면 질문할 수 없다")
	void requiresLogin() throws Exception {
		expectError(postJson(ASSISTANT, null, body("question", QUESTION)), ErrorCode.UNAUTHORIZED);
		verify(generator, never()).answer(any());
	}

	// ----- 도우미 -----

	private long requestAndApprove(final Cookie devCookie, final long noteId) throws Exception {
		final long registrationId = createdResponse(postJson(MY_REGISTRATIONS, devCookie, body("noteId", noteId)))
			.get("id").asLong();
		readResponse(postEmpty(adminCookie(), HUB_REGISTRATIONS + "/{id}/approve", registrationId));
		return registrationId;
	}

	private Cookie adminCookie() throws Exception {
		if (hubAdmin == null) {
			hubAdmin = saveUser("kbadmin01", USER_PASSWORD, SystemRole.USER, devTeam.getId());
			additionalRoleRepository.save(
				UserAdditionalRoleAssignment.of(hubAdmin.getId(), AdditionalRole.KNOWLEDGE_HUB_ADMIN));
		}
		return loginAs(hubAdmin);
	}

	private long noteId(final Cookie cookie, final String title, final String content) throws Exception {
		return createdResponse(postJson(NOTES, cookie, body("requestId", newRequestId(), "title", title, "content", content))).get("id").asLong();
	}

	private ResultActions postEmpty(final Cookie cookie, final String url, final Object... uriVariables)
		throws Exception {
		return mockMvc.perform(post(url, uriVariables).cookie(cookie).contentType(MediaType.APPLICATION_JSON));
	}

	private static JsonNode createdResponse(final ResultActions actions) throws Exception {
		final String json = actions.andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonMapper.builder().build().readTree(json).get("response");
	}
}
