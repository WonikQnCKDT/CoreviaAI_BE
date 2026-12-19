package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class SearchProjectNotesToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;

	private final NoteService noteService = mock(NoteService.class);
	private final NoteAccessPolicy noteAccessPolicy = mock(NoteAccessPolicy.class);
	private final ProjectAccessPolicy projectAccessPolicy = mock(ProjectAccessPolicy.class);
	private final ProjectFeatureAssignmentRepository featureRepository = mock(ProjectFeatureAssignmentRepository.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final SearchProjectNotesTool tool = new SearchProjectNotesTool(noteService, noteAccessPolicy,
		projectAccessPolicy, featureRepository, projectDataGuard, new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자, 노트 기능이 켜진 프로젝트, 읽을 수 있는 노트. 각 테스트가 필요하면 바꾼다. */
	@BeforeEach
	void allowAll() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
		when(featureRepository.existsByProjectIdAndFeature(PROJECT_ID, ProjectFeature.NOTE)).thenReturn(true);
		when(noteAccessPolicy.canRead(any(Note.class), any(Long.class))).thenReturn(true);
	}

	@Test
	@DisplayName("찾는 말이 제목이나 본문에 있는 노트만 보내고(대소문자 무시), 노트를 출처로 남기고, 조회했음을 표시한다")
	void findsMatchingNotes() {
		returnsNotes(PROJECT_ID, List.of(
			note(1L, "회의 정리", "이번 주 회의에서 일정을 논의했다."),
			note(2L, "API 명세", "로그인 api의 요청과 응답을 정리했다."),
			note(3L, "디자인 메모", "버튼 색을 바꾼다.")));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, "Api", context(collector));

		assertThat(result)
			.contains("\"id\":2", "\"title\":\"API 명세\"", "\"excerpt\":\"로그인 api의 요청과 응답을 정리했다.\"")
			.contains("\"projectId\":7", "\"hasMore\":false", "\"query\":\"Api\"")
			.doesNotContain("회의 정리", "디자인 메모");
		assertThat(collector.sources())
			.containsExactly(new AgentSource(AgentSourceType.NOTE, 2L, "API 명세", null, null));
		assertThat(collector.searched()).isTrue();
	}

	@Test
	@DisplayName("띄어쓰기로 나눈 단어가 모두 들어 있어야 찾고, 하나라도 없으면 찾지 못해도 조회했음은 표시한다")
	void requiresAllWords() {
		returnsNotes(PROJECT_ID, List.of(
			note(1L, "회의 정리", "일정을 논의했다."),
			note(2L, "API 명세", "로그인 요청을 정리했다.")));
		final ToolCallCollector both = new ToolCallCollector();
		final ToolCallCollector none = new ToolCallCollector();

		final String found = tool.searchProjectNotes(PROJECT_ID, "회의 일정", context(both));
		final String missing = tool.searchProjectNotes(PROJECT_ID, "회의 로그인", context(none));

		assertThat(found).contains("\"id\":1").doesNotContain("\"id\":2");
		assertThat(missing).contains("\"items\":[]");
		assertThat(none.sources()).isEmpty();
		assertThat(none.searched()).isTrue();
	}

	@Test
	@DisplayName("찾는 말은 5단어까지만 쓴다")
	void usesAtMostFiveWords() {
		returnsNotes(PROJECT_ID, List.of(note(1L, "가 나 다 라 마", "본문")));

		final String result = tool.searchProjectNotes(PROJECT_ID, "가 나 다 라 마 바", context(new ToolCallCollector()));

		assertThat(result).contains("\"id\":1");
	}

	@Test
	@DisplayName("찾는 말을 비우면 최근 노트를 5건까지 보내고, 더 있으면 hasMore를 true로 알린다")
	void listsRecentNotesWhenQueryBlank() {
		final List<Note> many = new ArrayList<>();
		for (long id = 1; id <= 7; id++) {
			many.add(note(id, "노트 " + id, "본문 " + id));
		}
		returnsNotes(PROJECT_ID, many);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, "  ", context(collector));

		assertThat(result).contains("\"id\":1,", "\"id\":5,", "\"hasMore\":true")
			.doesNotContain("\"id\":6,").doesNotContain("\"query\"");
		assertThat(collector.sources()).hasSize(SearchProjectNotesTool.LIMIT);
		assertThat(tool.searchProjectNotes(PROJECT_ID, null, context(new ToolCallCollector()))).contains("\"id\":1,");
	}

	@Test
	@DisplayName("읽을 권한이 없는 노트는 보내지도 출처로 남기지도 않는다")
	void skipsUnreadableNotes() {
		final Note secret = note(1L, "비공개 API", "내용");
		final Note open = note(2L, "공개 API", "내용");
		returnsNotes(PROJECT_ID, List.of(secret, open));
		when(noteAccessPolicy.canRead(secret, USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, "API", context(collector));

		assertThat(result).contains("\"id\":2").doesNotContain("비공개");
		assertThat(collector.sources()).hasSize(1);
	}

	@Test
	@DisplayName("모델에 보내는 제목·발췌에서 공정·담당자·고객 정보를 가리고, 출처 제목은 그대로 둔다")
	void masksTextSentToModel() {
		returnsNotes(PROJECT_ID, List.of(note(1L, "고객사: 가상고객", "공정명: 가상공정 점검 메모")));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, "점검", context(collector));

		assertThat(result).contains("고객사: ****", "공정명: ****").doesNotContain("가상고객", "가상공정");
		assertThat(collector.sources()).first()
			.isEqualTo(new AgentSource(AgentSourceType.NOTE, 1L, "고객사: 가상고객", null, null));
	}

	@Test
	@DisplayName("본문 발췌는 400자까지만 보낸다")
	void capsExcerpt() {
		returnsNotes(PROJECT_ID, List.of(note(1L, "긴 노트", "가".repeat(500))));

		final String result = tool.searchProjectNotes(PROJECT_ID, null, context(new ToolCallCollector()));

		assertThat(result).contains("가".repeat(400)).doesNotContain("가".repeat(401));
	}

	@Test
	@DisplayName("제목이나 본문이 비어 있는 노트도 오류 없이 다루고, 출처 제목은 '노트'로 대신한다")
	void handlesEmptyTitleAndContent() {
		returnsNotes(PROJECT_ID, List.of(note(1L, null, null)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, null, context(collector));

		assertThat(result).contains("\"id\":1", "\"title\":\"\"", "\"excerpt\":\"\"");
		assertThat(collector.sources()).containsExactly(new AgentSource(AgentSourceType.NOTE, 1L, "노트", null, null));
	}

	@Test
	@DisplayName("노트 기능이 꺼진 프로젝트는 NOTES_DISABLED이고 목록을 읽지 않는다")
	void reportsNotesDisabled() {
		when(featureRepository.existsByProjectIdAndFeature(PROJECT_ID, ProjectFeature.NOTE)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjectNotes(PROJECT_ID, "API", context(collector));

		assertThat(result).isEqualTo("{\"error\":\"NOTES_DISABLED\"}");
		verifyNoInteractions(noteService);
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("볼 수 없거나 없는 프로젝트는 PROJECT_NOT_FOUND, 그 밖의 조회 실패는 NOTE_SEARCH_UNAVAILABLE이다")
	void mapsServiceErrors() {
		when(projectAccessPolicy.getVisibleProject(USER_ID, 8L)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));
		when(featureRepository.existsByProjectIdAndFeature(9L, ProjectFeature.NOTE)).thenReturn(true);
		when(noteService.listProjectNotes(9L)).thenThrow(new CustomException(ErrorCode.NOTE_NOT_FOUND));

		assertThat(tool.searchProjectNotes(8L, "API", context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_NOT_FOUND\"}");
		assertThat(tool.searchProjectNotes(9L, "API", context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"NOTE_SEARCH_UNAVAILABLE\"}");
	}

	@Test
	@DisplayName("프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)는 PROJECT_DATA_NOT_ALLOWED이고 아무것도 조회하지 않는다")
	void deniesSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);

		final String result = tool.searchProjectNotes(PROJECT_ID, "API", context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(noteService, projectAccessPolicy);
	}

	@Test
	@DisplayName("권한 확인이 실패하면 NOTE_SEARCH_UNAVAILABLE이고 아무것도 조회하지 않는다")
	void reportsGuardFailure() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.PROJECT_NOT_FOUND));

		final String result = tool.searchProjectNotes(PROJECT_ID, "API", context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"NOTE_SEARCH_UNAVAILABLE\"}");
		verifyNoInteractions(noteService, projectAccessPolicy);
	}

	@Test
	@DisplayName("질문자 정보가 없으면 UNAUTHORIZED, 찾는 말이 200자를 넘으면 INVALID_QUERY이고 아무것도 조회하지 않는다")
	void validatesInput() {
		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));

		assertThat(tool.searchProjectNotes(PROJECT_ID, "API", noUser)).isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		assertThat(tool.searchProjectNotes(PROJECT_ID, "가".repeat(201), context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_QUERY\"}");
		verifyNoInteractions(noteService, projectAccessPolicy, projectDataGuard);
	}

	@Test
	@DisplayName("프로젝트 ID가 없거나 0이면 화면의 프로젝트를 쓰고, 화면에도 없으면 PROJECT_REQUIRED를 돌려준다")
	void usesScreenProject() {
		when(featureRepository.existsByProjectIdAndFeature(9L, ProjectFeature.NOTE)).thenReturn(true);
		returnsNotes(9L, List.of(note(1L, "노트", "내용")));

		tool.searchProjectNotes(0L, null, contextOnProject(new ToolCallCollector(), 9L));

		verify(projectAccessPolicy).getVisibleProject(USER_ID, 9L);
		verify(noteService).listProjectNotes(9L);
		assertThat(tool.searchProjectNotes(null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
	}

	private void returnsNotes(final Long projectId, final List<Note> notes) {
		when(noteService.listProjectNotes(projectId)).thenReturn(notes);
	}

	private static Note note(final Long id, final String title, final String content) {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(id);
		when(note.getTitle()).thenReturn(title);
		when(note.getContent()).thenReturn(content);
		return note;
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector));
	}

	private static ToolContext contextOnProject(final ToolCallCollector collector, final Long projectId) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector,
			ToolContextKeys.PROJECT_ID, projectId));
	}
}
