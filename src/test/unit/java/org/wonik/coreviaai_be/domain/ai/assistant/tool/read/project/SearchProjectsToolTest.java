package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectStatus;
import org.wonik.coreviaai_be.domain.project.service.ProjectQueryService;
import org.wonik.coreviaai_be.domain.project.service.result.NamedRef;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorCodec;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

class SearchProjectsToolTest {

	private static final Long USER_ID = 4L;
	private static final CursorPageRequest FIRST_PAGE = CursorPageRequest.of(null, SearchProjectsTool.PAGE_SIZE);

	private final ProjectQueryService projectQueryService = mock(ProjectQueryService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final SearchProjectsTool tool = new SearchProjectsTool(projectQueryService, projectDataGuard,
			new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자(USER·EXECUTIVE). 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	@Test
	@DisplayName("모델용 프로젝트명과 검색어의 등록 용어를 가린다")
	void masksProjectFields() {
		final SearchProjectsTool protectedTool = new SearchProjectsTool(projectQueryService, projectDataGuard,
			new AssistantTextMasker("가상상호,OPS-01"));
		returnsPage(FIRST_PAGE, List.of(summary(30L, "OPS-01", "가상상호 일정", List.of())), null);

		final String result = protectedTool.searchProjects("가상상호", context(new ToolCallCollector()));

		assertThat(result).contains("**** 일정", "\"projectId\":30").doesNotContain("가상상호", "OPS-01");
	}

	@Test
	@DisplayName("목록 화면과 같은 서비스(보관 제외)로 읽고, 이름 일부로 찾은 프로젝트의 ID·코드·이름·상태·기간·내 역할만 보낸다")
	void findsByPartialNameWithAllowedFieldsOnly() {
		returnsPage(FIRST_PAGE, List.of(
			summary(30L, "OPS-01", "사내 업무포털 고도화", List.of(ProjectActor.PM)),
			summary(20L, "ERP-02", "ERP 재구축", List.of())), null);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjects("포털 고도화", context(collector));

		verify(projectQueryService).findPage(USER_ID, FIRST_PAGE, null, null, null, false);
		assertThat(result)
			.contains("\"query\":\"포털 고도화\"", "\"matched\":1", "\"exactMatches\":0", "\"hasMore\":false",
				"\"complete\":true", "\"archivedIncluded\":false")
			.contains("\"projectId\":30,\"code\":\"OPS-01\",\"name\":\"사내 업무포털 고도화\",\"status\":\"IN_PROGRESS\","
				+ "\"startDate\":\"2026-09-01\",\"endDate\":\"2026-12-18\",\"myRoles\":[\"PM\"],\"exactMatch\":false")
			.doesNotContain("ERP 재구축", "김서연", "품질팀");
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("프로젝트를 찾아도 '조회했음'을 표시하지 않는다(출처가 없어 최종 답이 '관련 문서 없음'으로 바뀌는 것을 막는다)")
	void doesNotMarkSearched() {
		returnsPage(FIRST_PAGE, List.of(summary(30L, "OPS-01", "사내 업무포털 고도화", List.of())), null);
		final ToolCallCollector collector = new ToolCallCollector();

		tool.searchProjects("포털", context(collector));

		assertThat(collector.searched()).isFalse();
		assertThat(collector.sources()).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@CsvSource(delimiter = '|', value = {
		"업무 포털",
		"업무포털고도화",
		"사내 업무포털 고도화 프로젝트",
		"ops-01"
	})
	@DisplayName("띄어쓰기·대소문자와 끝의 '프로젝트'는 무시하고 찾는다")
	void ignoresSpacesCaseAndProjectSuffix(final String query) {
		returnsPage(FIRST_PAGE, List.of(summary(30L, "OPS-01", "사내 업무포털 고도화", List.of())), null);

		final String result = tool.searchProjects(query, context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":1", "\"projectId\":30");
	}

	@Test
	@DisplayName("이름이나 코드가 그대로 같은 프로젝트를 앞에 두고 exactMatch=true로 표시한다")
	void putsExactMatchFirst() {
		returnsPage(FIRST_PAGE, List.of(
			summary(31L, "OPS-02", "사내 업무포털 고도화 2차", List.of()),
			summary(30L, "OPS-01", "사내 업무포털 고도화", List.of())), null);

		final String result = tool.searchProjects("사내 업무포털 고도화 프로젝트", context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":2", "\"exactMatches\":1");
		assertThat(result.indexOf("\"projectId\":30")).isLessThan(result.indexOf("\"projectId\":31"));
		assertThat(result).contains("\"name\":\"사내 업무포털 고도화\",\"status\":\"IN_PROGRESS\","
			+ "\"startDate\":\"2026-09-01\",\"endDate\":\"2026-12-18\",\"myRoles\":[],\"exactMatch\":true");
	}

	@Test
	@DisplayName("이름이 정말 '프로젝트'로 끝나면 그대로 입력했을 때 완전 일치로 찾는다")
	void exactMatchKeepsRealProjectSuffix() {
		returnsPage(FIRST_PAGE, List.of(summary(40L, "ERP-01", "ERP 프로젝트", List.of())), null);

		final String result = tool.searchProjects("ERP 프로젝트", context(new ToolCallCollector()));

		assertThat(result).contains("\"exactMatches\":1", "\"exactMatch\":true");
	}

	@Test
	@DisplayName("같은 이름이 둘이면 둘 다 완전 일치로 보내 모델이 사용자에게 다시 묻게 한다")
	void reportsDuplicateNames() {
		returnsPage(FIRST_PAGE, List.of(
			summary(31L, "OPS-02", "업무포털", List.of()),
			summary(30L, "OPS-01", "업무포털", List.of())), null);

		final String result = tool.searchProjects("업무포털", context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":2", "\"exactMatches\":2", "\"projectId\":31", "\"projectId\":30");
	}

	@Test
	@DisplayName("검색어를 비우면 볼 수 있는 프로젝트 목록을 그대로 준다")
	void blankQueryListsVisibleProjects() {
		returnsPage(FIRST_PAGE, List.of(
			summary(31L, "OPS-02", "업무포털", List.of()),
			summary(20L, "ERP-02", "ERP 재구축", List.of())), null);

		final String result = tool.searchProjects("  ", context(new ToolCallCollector()));

		assertThat(result).contains("\"query\":null", "\"matched\":2", "\"exactMatches\":0", "\"projectId\":31", "\"projectId\":20");
	}

	@Test
	@DisplayName("찾는 프로젝트가 없고 목록을 다 읽었으면 빈 결과와 complete=true를 준다")
	void noMatchAfterReadingAll() {
		returnsPage(FIRST_PAGE, List.of(summary(20L, "ERP-02", "ERP 재구축", List.of())), null);

		final String result = tool.searchProjects("포털", context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":0", "\"hasMore\":false", "\"complete\":true", "\"items\":[]");
	}

	@Test
	@DisplayName("다음 페이지가 있으면 커서로 이어서 읽는다")
	void readsNextPageWithCursor() {
		final String cursor = CursorCodec.encode(20L);
		final CursorPageRequest secondPage = CursorPageRequest.of(cursor, SearchProjectsTool.PAGE_SIZE);
		returnsPage(FIRST_PAGE, List.of(summary(30L, "OPS-01", "ERP 연계", List.of())), cursor);
		returnsPage(secondPage, List.of(summary(10L, "OPS-00", "사내 업무포털", List.of())), null);

		final String result = tool.searchProjects("업무포털", context(new ToolCallCollector()));

		verify(projectQueryService).findPage(USER_ID, secondPage, null, null, null, false);
		assertThat(result).contains("\"matched\":1", "\"projectId\":10", "\"complete\":true");
	}

	@Test
	@DisplayName("최대 횟수까지 읽어도 남아 있으면 그만 읽고, 일부만 봤다고 complete=false·hasMore=true로 알린다")
	void stopsAfterMaxPages() {
		final String cursor = CursorCodec.encode(1L);
		// 가짜 프로젝트를 먼저 만든다. thenReturn(...) 안에서 만들면 그 안의 가짜 설정과 겹쳐 Mockito가 멈춘다.
		final List<ProjectSummaryResult> page = List.of(summary(5L, "ERP-05", "ERP", List.of()));
		when(projectQueryService.findPage(anyLong(), any(), isNull(), isNull(), isNull(), anyBoolean()))
			.thenReturn(new CursorPage<>(page, cursor, true));

		final String result = tool.searchProjects("포털", context(new ToolCallCollector()));

		verify(projectQueryService, times(SearchProjectsTool.MAX_PAGES))
			.findPage(eq(USER_ID), any(), isNull(), isNull(), isNull(), eq(false));
		assertThat(result).contains("\"matched\":0", "\"hasMore\":true", "\"complete\":false");
	}

	@Test
	@DisplayName("한 번에 15건까지만 보내고, 더 있으면 matched와 hasMore=true로 알린다")
	void limitsItems() {
		returnsPage(FIRST_PAGE, IntStream.rangeClosed(1, SearchProjectsTool.LIMIT + 2)
			.mapToObj(i -> summary((long) i, "P-" + i, "포털 " + i, List.of()))
			.toList(), null);

		final String result = tool.searchProjects("포털", context(new ToolCallCollector()));

		assertThat(result).contains("\"matched\":17", "\"hasMore\":true", "\"complete\":true");
		assertThat(result.split("\"projectId\"", -1)).hasSize(SearchProjectsTool.LIMIT + 1);
	}

	@Test
	@DisplayName("시스템 관리자는 프로젝트 서비스를 부르기 전에 막는다")
	void blocksSystemAdmin() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.searchProjects("포털", context(collector));

		assertThat(result).isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(projectQueryService);
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("권한 확인이나 목록 조회가 실패하면 원인을 숨기고 PROJECTS_UNAVAILABLE을 준다")
	void hidesFailures() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));
		assertThat(tool.searchProjects("포털", context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECTS_UNAVAILABLE\"}");

		final SearchProjectsTool other = new SearchProjectsTool(projectQueryService, allowAll(), new AssistantTextMasker(""));
		when(projectQueryService.findPage(anyLong(), any(), any(), any(), any(), anyBoolean()))
			.thenThrow(new CustomException(ErrorCode.USER_NOT_FOUND));
		assertThat(other.searchProjects("포털", context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECTS_UNAVAILABLE\"}");
	}

	@Test
	@DisplayName("로그인 사용자가 없거나 검색어가 너무 길면 조회하지 않고 오류 코드만 준다")
	void rejectsBadInput() {
		assertThat(tool.searchProjects("포털", new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()))))
			.isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		assertThat(tool.searchProjects("가".repeat(201), context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_QUERY\"}");
		verifyNoInteractions(projectQueryService);
	}

	@ParameterizedTest(name = "[{index}] \"{0}\" -> \"{1}\"")
	@CsvSource(delimiter = '|', value = {
		"포털 고도화 프로젝트|포털고도화",
		"포털 고도화|포털고도화",
		"프로젝트|프로젝트",
		"ERP Project|erpproject"
	})
	@DisplayName("검색어는 띄어쓰기를 지우고 소문자로 바꾼 뒤 끝의 '프로젝트'만 뗀다")
	void keywordNormalization(final String input, final String expected) {
		assertThat(SearchProjectsTool.keywordOf(input)).isEqualTo(expected);
	}

	private void returnsPage(final CursorPageRequest page, final List<ProjectSummaryResult> items, final String nextCursor) {
		when(projectQueryService.findPage(USER_ID, page, null, null, null, false))
			.thenReturn(new CursorPage<>(items, nextCursor, nextCursor != null));
	}

	private ProjectDataGuard allowAll() {
		final ProjectDataGuard guard = mock(ProjectDataGuard.class);
		when(guard.canReadProjects(USER_ID)).thenReturn(true);
		return guard;
	}

	/** PM·부서 이름은 서비스 결과에 있어도 모델에 보내지 않는지 확인하려고 일부러 채운다. */
	private static ProjectSummaryResult summary(
		final Long id,
		final String code,
		final String name,
		final List<ProjectActor> myActors
	) {
		final Project project = mock(Project.class);
		when(project.getId()).thenReturn(id);
		when(project.getCode()).thenReturn(code);
		when(project.getName()).thenReturn(name);
		when(project.getStatus()).thenReturn(ProjectStatus.IN_PROGRESS);
		when(project.getStartDate()).thenReturn(LocalDate.of(2026, 9, 1));
		when(project.getEndDate()).thenReturn(LocalDate.of(2026, 12, 18));
		return new ProjectSummaryResult(project, List.of(new NamedRef(1L, "품질팀")), List.of(new NamedRef(2L, "김서연")), myActors);
	}

	private static ToolContext context(final ToolCallCollector collector) {
		return new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, collector));
	}
}
