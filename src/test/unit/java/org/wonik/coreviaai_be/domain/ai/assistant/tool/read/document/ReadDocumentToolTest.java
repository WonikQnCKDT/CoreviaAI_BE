package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingAttendeeResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteView;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.type.WbsTaskStatus;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskDetail;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class ReadDocumentToolTest {

	private static final Long USER_ID = 4L;
	private static final Long PROJECT_ID = 7L;
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private final NoteService noteService = mock(NoteService.class);
	private final KnowledgeHubBrowseService knowledgeService = mock(KnowledgeHubBrowseService.class);
	private final KnowledgeHubCompanyNoteService companyNoteService = mock(KnowledgeHubCompanyNoteService.class);
	private final MeetingService meetingService = mock(MeetingService.class);
	private final TaskDetailService taskDetailService = mock(TaskDetailService.class);
	private final ProjectDataGuard projectDataGuard = mock(ProjectDataGuard.class);
	private final ReadDocumentTool tool = new ReadDocumentTool(
		noteService, knowledgeService, companyNoteService, meetingService, taskDetailService, projectDataGuard,
		new AssistantTextMasker(""));

	/** 기본은 프로젝트 데이터를 볼 수 있는 사용자. 시스템 관리자 테스트만 바꾼다. */
	@BeforeEach
	void allowProjects() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(true);
	}

	// ---- 노트 ----

	@Test
	@DisplayName("제목과 본문 경계의 이메일을 자르기 전에 가리고, 후속 조회는 가린 본문 기준으로 이어진다")
	void masksBeforeTruncatingAndPaging() {
		final String prefix = "가".repeat(2993) + " ";
		final String suffix = " 다음 업무 검토";
		final String title = "나".repeat(94) + " title@example.invalid";
		returnsNote(11L, title, prefix + "boundary@example.invalid" + suffix);
		final String masked = prefix + "****" + suffix;

		final String first = tool.readDocument("NOTE", 11L, null, 0, context(new ToolCallCollector()));
		final String second = tool.readDocument("NOTE", 11L, null, 3000, context(new ToolCallCollector()));

		assertThat(first).contains("\"nextOffset\":3000", "\"totalLength\":" + masked.length(),
			masked.substring(0, 3000), "나 ****").doesNotContain("bound", " tit", "example.invalid");
		assertThat(second).contains("\"content\":\"" + masked.substring(3000) + "\"", "\"hasMore\":false")
			.doesNotContain("ary@", "example.invalid");
	}

	@Test
	@DisplayName("회의록 필드에서 작성자, 참석자, 할 일 담당자를 숨기고 화면 출처는 그대로 둔다")
	void masksMeetingDetails() {
		final Instant at = kst("2026-12-15T14:00");
		when(meetingService.get(USER_ID, PROJECT_ID, 31L)).thenReturn(new MeetingDetailResult(31L, PROJECT_ID,
			"김서연 회의", at, "가상참석자가 검토", 2L, "김서연", 1L,
			List.of(new MeetingAttendeeResult(1L, 2L, "가상참석자", false)),
			List.of(decision("김서연 결정")), List.of(action("박세훈 확인", null, ActionItemStatus.OPEN, 77L)), at, at));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("MEETING", 31L, PROJECT_ID, 0, context(collector));

		assertThat(result).contains("**** 회의", "****가 검토", "**** 결정", "**** 확인")
			.doesNotContain("김서연", "가상참석자", "박세훈");
		assertThat(collector.sources().get(0).title()).isEqualTo("김서연 회의");
	}

	@Test
	@DisplayName("업무 제목, 설명, 완료 조건에서 담당자, 등록자, 고객사를 가린다")
	void masksTaskDetails() {
		returnsTask(77L, "박세훈 검토", "김서연 승인", "고객사: 가상업체", null, null, WbsTaskStatus.TODO, 0);

		final String result = tool.readDocument("TASK", 77L, PROJECT_ID, 0, context(new ToolCallCollector()));

		assertThat(result).contains("**** 검토", "**** 승인", "고객사: ****")
			.doesNotContain("김서연", "박세훈", "가상업체");
	}

	@Test
	@DisplayName("노트 ID로 본문을 읽고, 출처로 남기되 '조회했음'은 표시하지 않는다")
	void readsNote() {
		returnsNote(11L, "주간 정리", "이번 주에는 로그인 화면을 만들었다.");
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("NOTE", 11L, null, null, context(collector));

		verify(noteService).getNote(USER_ID, 11L);
		assertThat(result)
			.contains("\"offset\":0", "\"totalLength\":20", "\"hasMore\":false", "\"nextOffset\":null")
			.contains("\"kind\":\"NOTE\",\"id\":11,\"title\":\"주간 정리\"")
			.contains("\"content\":\"이번 주에는 로그인 화면을 만들었다.\"");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.NOTE, 11L, "주간 정리", null, null));
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("sourceType은 소문자로 보내도 읽는다")
	void sourceTypeIsCaseInsensitive() {
		returnsNote(11L, "주간 정리", "본문");

		assertThat(tool.readDocument(" note ", 11L, null, null, context(new ToolCallCollector())))
			.contains("\"kind\":\"NOTE\"");
	}

	@Test
	@DisplayName("노트 ID를 비우면(0 포함) 사용자가 보고 있는 노트를 읽는다")
	void readsScreenNoteWhenIdIsEmpty() {
		returnsNote(55L, "보고 있는 노트", "본문");
		final ToolContext screen = new ToolContext(Map.of(
			ToolContextKeys.USER_ID, USER_ID,
			ToolContextKeys.COLLECTOR, new ToolCallCollector(),
			ToolContextKeys.NOTE_ID, 55L));

		assertThat(tool.readDocument("NOTE", null, null, null, screen)).contains("\"id\":55");
		assertThat(tool.readDocument("NOTE", 0L, null, null, screen)).contains("\"id\":55");
		verify(noteService, org.mockito.Mockito.times(2)).getNote(USER_ID, 55L);
	}

	@Test
	@DisplayName("노트 ID도 없고 보고 있는 노트도 없으면 SOURCE_ID_REQUIRED")
	void noteNeedsId() {
		assertThat(tool.readDocument("NOTE", null, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"SOURCE_ID_REQUIRED\"}");
		verifyNoInteractions(noteService);
	}

	@Test
	@DisplayName("없는 노트와 볼 수 없는 노트는 같은 NOT_FOUND로 알린다")
	void noteNotFound() {
		when(noteService.getNote(USER_ID, 99L)).thenThrow(new CustomException(ErrorCode.NOTE_NOT_FOUND));
		final ToolCallCollector collector = new ToolCallCollector();

		assertThat(tool.readDocument("NOTE", 99L, null, null, context(collector)))
			.isEqualTo("{\"error\":\"NOT_FOUND\"}");
		assertThat(collector.sources()).isEmpty();
	}

	@Test
	@DisplayName("제목이 비어 있는 노트도 출처 제목을 대신 붙여 남긴다")
	void blankTitleGetsFallbackSourceTitle() {
		returnsNote(12L, "", "본문");
		final ToolCallCollector collector = new ToolCallCollector();

		tool.readDocument("NOTE", 12L, null, null, context(collector));

		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.NOTE, 12L, "노트", null, null));
	}

	// ---- 지식 허브 ----

	@Test
	@DisplayName("KB 문서는 승인된 버전을 읽고 versionNo를 함께 보낸다")
	void readsKnowledge() {
		when(knowledgeService.getPublished(USER_ID, 21L))
			.thenReturn(new KnowledgeHubEntryView(21L, 5L, 9L, 3, "보안 가이드", "비밀번호는 90일마다 바꾼다."));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("KB", 21L, null, null, context(collector));

		assertThat(result)
			.contains("\"kind\":\"KB\",\"id\":21,\"title\":\"보안 가이드\",\"versionNo\":3")
			.contains("\"content\":\"비밀번호는 90일마다 바꾼다.\"");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.KB, 21L, "보안 가이드", 3, null));
	}

	@Test
	@DisplayName("KB는 ID가 꼭 필요하고, 없는(또는 볼 수 없는) 문서는 NOT_FOUND다")
	void knowledgeErrors() {
		assertThat(tool.readDocument("KB", null, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"SOURCE_ID_REQUIRED\"}");
		when(knowledgeService.getPublished(USER_ID, 99L))
			.thenThrow(new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));

		assertThat(tool.readDocument("KB", 99L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"NOT_FOUND\"}");
	}

	@Test
	@DisplayName("전사 공용 문서는 본문을 읽고 COMPANY_NOTE 출처로 남긴다")
	void readsCompanyNote() {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(21L);
		when(note.getTitle()).thenReturn("네이버 오픈 API 종류");
		when(note.getContent()).thenReturn("검색, 지도, 번역");
		when(companyNoteService.get(21L)).thenReturn(note);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("COMPANY_NOTE", 21L, null, null, context(collector));

		assertThat(result)
			.contains("\"kind\":\"COMPANY_NOTE\",\"id\":21,\"title\":\"네이버 오픈 API 종류\"")
			.contains("\"content\":\"검색, 지도, 번역\"");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.COMPANY_NOTE, 21L, "네이버 오픈 API 종류", null, null));
	}

	@Test
	@DisplayName("전사 공용 문서는 ID가 꼭 필요하고, 없는 문서는 NOT_FOUND다")
	void companyNoteErrors() {
		assertThat(tool.readDocument("COMPANY_NOTE", null, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"SOURCE_ID_REQUIRED\"}");
		when(companyNoteService.get(99L)).thenThrow(new CustomException(ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND));

		assertThat(tool.readDocument("COMPANY_NOTE", 99L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"NOT_FOUND\"}");
	}

	@Test
	@DisplayName("노트·KB의 알 수 없는 읽기 실패는 DOCUMENT_UNAVAILABLE로만 알리고 원문 메시지는 숨긴다")
	void unknownFailureIsHidden() {
		when(noteService.getNote(USER_ID, 1L)).thenThrow(new CustomException(ErrorCode.INTERNAL_SERVER_ERROR));

		final String result = tool.readDocument("NOTE", 1L, null, null, context(new ToolCallCollector()));

		assertThat(result).isEqualTo("{\"error\":\"DOCUMENT_UNAVAILABLE\"}");
	}

	// ---- 회의록 ----

	@Test
	@DisplayName("회의록은 본문과 결정 사항·할 일을 읽고, 작성자·참석자·담당자 이름은 보내지 않는다")
	void readsMeetingWithoutNames() {
		returnsMeeting(31L, "권한 정책 회의", "2026-12-15T14:00", "권한 체계를 논의했다.",
			List.of(decision("권한을 3단계로 줄인다")),
			List.of(action("권한 설계서 수정", "2026-12-20", ActionItemStatus.OPEN, 77L)));
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("MEETING", 31L, PROJECT_ID, null, context(collector));

		verify(meetingService).get(USER_ID, PROJECT_ID, 31L);
		assertThat(result)
			.contains("\"kind\":\"MEETING\",\"id\":31,\"title\":\"권한 정책 회의\",\"heldAt\":\"2026-12-15T14:00\"")
			.contains("\"decisions\":[\"권한을 3단계로 줄인다\"]", "\"decisionsTruncated\":false")
			.contains("\"actionItems\":[{\"content\":\"권한 설계서 수정\",\"dueDate\":\"2026-12-20\","
				+ "\"status\":\"OPEN\",\"linkedTaskId\":77}]")
			.contains("\"content\":\"권한 체계를 논의했다.\"")
			.doesNotContain("김서연", "박세훈", "authorName", "attendees");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.MEETING, 31L, "권한 정책 회의", null, LocalDate.parse("2026-12-15")));
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("회의록의 프로젝트 ID를 비우거나 0으로 보내면 화면의 프로젝트를 쓰고, 둘 다 없으면 PROJECT_REQUIRED")
	void meetingProjectFallback() {
		returnsMeeting(31L, "회의", "2026-12-15T14:00", "본문", List.of(), List.of());

		assertThat(tool.readDocument("MEETING", 31L, 0L, null, contextOnProject(new ToolCallCollector(), PROJECT_ID)))
			.contains("\"kind\":\"MEETING\"");
		assertThat(tool.readDocument("MEETING", 31L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");
	}

	@Test
	@DisplayName("시스템 관리자는 회의록·업무를 읽을 수 없고 서비스를 부르지도 않는다")
	void adminCannotReadProjectData() {
		when(projectDataGuard.canReadProjects(USER_ID)).thenReturn(false);

		assertThat(tool.readDocument("MEETING", 31L, PROJECT_ID, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		assertThat(tool.readDocument("TASK", 31L, PROJECT_ID, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_DATA_NOT_ALLOWED\"}");
		verifyNoInteractions(meetingService, taskDetailService);
	}

	@Test
	@DisplayName("회의록 오류는 NOT_FOUND·PROJECT_NOT_FOUND·MEETINGS_DISABLED·MEETINGS_UNAVAILABLE로 나눠 알린다")
	void meetingErrors() {
		failMeeting(ErrorCode.MEETING_NOT_FOUND, "NOT_FOUND");
		failMeeting(ErrorCode.PROJECT_NOT_FOUND, "PROJECT_NOT_FOUND");
		failMeeting(ErrorCode.FEATURE_DISABLED, "MEETINGS_DISABLED");
		failMeeting(ErrorCode.INTERNAL_SERVER_ERROR, "MEETINGS_UNAVAILABLE");
	}

	@Test
	@DisplayName("결정 사항과 할 일이 많으면 8개·6개까지만 보내고 잘렸다고 밝힌다")
	void meetingItemsAreCapped() {
		final List<MeetingDecisionResult> decisions = new ArrayList<>();
		final List<MeetingActionItemResult> actions = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			decisions.add(decision("결정 " + i));
			actions.add(action("할 일 " + i, null, ActionItemStatus.OPEN, null));
		}
		returnsMeeting(31L, "회의", "2026-12-15T14:00", "본문", decisions, actions);

		final String result = tool.readDocument("MEETING", 31L, PROJECT_ID, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"decisionsTruncated\":true", "\"actionItemsTruncated\":true",
			"결정 7", "할 일 5").doesNotContain("결정 8", "할 일 6");
	}

	// ---- 업무 ----

	@Test
	@DisplayName("업무는 설명을 본문으로, 완료 조건·기간·상태·진행률을 보내고 담당자·등록자 이름은 보내지 않는다")
	void readsTask() {
		returnsTask(77L, "로그인 화면 개발", "로그인 화면을 만든다.", "화면이 열리고 로그인된다",
			LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-19"), WbsTaskStatus.IN_PROGRESS, 40);
		final ToolCallCollector collector = new ToolCallCollector();

		final String result = tool.readDocument("TASK", 77L, PROJECT_ID, null, context(collector));

		verify(taskDetailService).find(USER_ID, PROJECT_ID, 77L);
		assertThat(result)
			.contains("\"kind\":\"TASK\",\"id\":77,\"title\":\"로그인 화면 개발\",\"status\":\"IN_PROGRESS\",\"progress\":40")
			.contains("\"start\":\"2026-12-10\",\"due\":\"2026-12-19\"")
			.contains("\"completionCriteria\":\"화면이 열리고 로그인된다\"")
			.contains("\"content\":\"로그인 화면을 만든다.\"")
			.doesNotContain("김서연", "박세훈", "assignee", "createdBy", "comment");
		assertThat(collector.sources()).containsExactly(
			new AgentSource(AgentSourceType.TASK, 77L, "로그인 화면 개발", null, null));
		assertThat(collector.searched()).isFalse();
	}

	@Test
	@DisplayName("설명이 비어 있는 업무도 오류 없이 빈 본문으로 읽는다")
	void taskWithoutDescription() {
		returnsTask(77L, "빈 업무", null, null, null, null, WbsTaskStatus.TODO, 0);

		final String result = tool.readDocument("TASK", 77L, PROJECT_ID, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"content\":\"\"", "\"totalLength\":0", "\"hasMore\":false",
			"\"start\":null", "\"due\":null");
	}

	@Test
	@DisplayName("업무의 프로젝트 ID를 비우면 화면의 프로젝트를 쓰고, 오류는 NOT_FOUND 등으로 나눠 알린다")
	void taskProjectFallbackAndErrors() {
		returnsTask(77L, "업무", "설명", null, null, null, WbsTaskStatus.TODO, 0);

		assertThat(tool.readDocument("TASK", 77L, null, null, contextOnProject(new ToolCallCollector(), PROJECT_ID)))
			.contains("\"kind\":\"TASK\"");
		assertThat(tool.readDocument("TASK", 77L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"PROJECT_REQUIRED\"}");

		failTask(ErrorCode.WBS_TASK_NOT_FOUND, "NOT_FOUND");
		failTask(ErrorCode.PROJECT_NOT_FOUND, "PROJECT_NOT_FOUND");
		failTask(ErrorCode.FEATURE_DISABLED, "TASKS_DISABLED");
		failTask(ErrorCode.INTERNAL_SERVER_ERROR, "TASKS_UNAVAILABLE");
	}

	// ---- 긴 본문 나눠 읽기 ----

	@Test
	@DisplayName("긴 본문은 3000자까지만 주고 hasMore·nextOffset으로 알리며, nextOffset으로 이어 읽으면 끝까지 읽힌다")
	void longContentIsReadInChunks() {
		final String body = "가".repeat(7000);
		returnsNote(11L, "긴 노트", body);

		final String first = tool.readDocument("NOTE", 11L, null, null, context(new ToolCallCollector()));
		assertThat(first).contains("\"offset\":0", "\"returnedLength\":3000", "\"totalLength\":7000",
			"\"hasMore\":true", "\"nextOffset\":3000");

		final String second = tool.readDocument("NOTE", 11L, null, 3000, context(new ToolCallCollector()));
		assertThat(second).contains("\"offset\":3000", "\"returnedLength\":3000", "\"hasMore\":true",
			"\"nextOffset\":6000");

		final String last = tool.readDocument("NOTE", 11L, null, 6000, context(new ToolCallCollector()));
		assertThat(last).contains("\"offset\":6000", "\"returnedLength\":1000", "\"hasMore\":false",
			"\"nextOffset\":null");
	}

	@Test
	@DisplayName("줄바꿈·따옴표가 많아 JSON이 길어져도 결과는 가드 제한(4000자) 안에 들어온다")
	void resultStaysWithinGuardLimit() {
		returnsNote(11L, "특수문자 노트", "\"줄\"\n".repeat(3000));

		final String result = tool.readDocument("NOTE", 11L, null, null, context(new ToolCallCollector()));

		assertThat(result.length()).isLessThanOrEqualTo(ToolResultLimiter.DEFAULT_MAX_CHARS - 100);
		assertThat(result).contains("\"hasMore\":true");
	}

	@Test
	@DisplayName("이모지 같은 두 칸짜리 글자의 한가운데에서 본문을 자르지 않는다")
	void doesNotSplitSurrogatePair() {
		final String body = "a".repeat(2999) + "😀" + "b".repeat(100);
		returnsNote(11L, "이모지", body);

		final String result = tool.readDocument("NOTE", 11L, null, null, context(new ToolCallCollector()));

		assertThat(result).contains("\"returnedLength\":2999", "\"nextOffset\":2999");
		assertThat(result).doesNotContain("\ud83d\"");
	}

	@Test
	@DisplayName("offset이 음수이거나 본문 길이 이상이면 INVALID_OFFSET")
	void invalidOffset() {
		returnsNote(11L, "노트", "짧은 본문");

		assertThat(tool.readDocument("NOTE", 11L, null, -1, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_OFFSET\"}");
		assertThat(tool.readDocument("NOTE", 11L, null, 5, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_OFFSET\"}");
	}

	// ---- 입력 검사 ----

	@Test
	@DisplayName("알 수 없는 종류는 INVALID_SOURCE_TYPE이고, 사용자가 없으면 UNAUTHORIZED이며 서비스를 부르지 않는다")
	void rejectsBadInput() {
		assertThat(tool.readDocument("FILE", 1L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_SOURCE_TYPE\"}");
		assertThat(tool.readDocument(null, 1L, null, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"INVALID_SOURCE_TYPE\"}");

		final ToolContext noUser = new ToolContext(Map.of(ToolContextKeys.COLLECTOR, new ToolCallCollector()));
		assertThat(tool.readDocument("NOTE", 1L, null, null, noUser))
			.isEqualTo("{\"error\":\"UNAUTHORIZED\"}");
		verifyNoInteractions(noteService, knowledgeService, meetingService, taskDetailService);
	}

	// ---- helpers ----

	private void returnsNote(final Long id, final String title, final String content) {
		final Note note = mock(Note.class);
		when(note.getId()).thenReturn(id);
		when(note.getTitle()).thenReturn(title);
		when(note.getContent()).thenReturn(content);
		when(noteService.getNote(USER_ID, id)).thenReturn(new NoteView(note, false));
	}

	private void returnsMeeting(
		final Long id,
		final String title,
		final String heldAtKst,
		final String content,
		final List<MeetingDecisionResult> decisions,
		final List<MeetingActionItemResult> actionItems
	) {
		final Instant at = kst(heldAtKst);
		when(meetingService.get(USER_ID, PROJECT_ID, id)).thenReturn(new MeetingDetailResult(id, PROJECT_ID, title, at,
			content, 2L, "김서연", 1L, List.of(), new ArrayList<>(decisions), new ArrayList<>(actionItems), at, at));
	}

	private void failMeeting(final ErrorCode code, final String expected) {
		doThrow(new CustomException(code)).when(meetingService).get(USER_ID, PROJECT_ID, 31L);
		assertThat(tool.readDocument("MEETING", 31L, PROJECT_ID, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	private void returnsTask(
		final Long id,
		final String name,
		final String description,
		final String completionCriteria,
		final LocalDate start,
		final LocalDate end,
		final WbsTaskStatus status,
		final int progress
	) {
		final WbsTask task = mock(WbsTask.class);
		when(task.getId()).thenReturn(id);
		when(task.getName()).thenReturn(name);
		when(task.getDescription()).thenReturn(description);
		when(task.getCompletionCriteria()).thenReturn(completionCriteria);
		when(task.getStartDate()).thenReturn(start);
		when(task.getEndDate()).thenReturn(end);
		when(task.getStatus()).thenReturn(status);
		when(task.getProgress()).thenReturn(progress);
		when(taskDetailService.find(USER_ID, PROJECT_ID, id))
			.thenReturn(new TaskDetail(task, Map.of(3L, "박세훈"), "김서연", false));
	}

	private void failTask(final ErrorCode code, final String expected) {
		doThrow(new CustomException(code)).when(taskDetailService).find(USER_ID, PROJECT_ID, 77L);
		assertThat(tool.readDocument("TASK", 77L, PROJECT_ID, null, context(new ToolCallCollector())))
			.isEqualTo("{\"error\":\"" + expected + "\"}");
	}

	private static MeetingDecisionResult decision(final String content) {
		return new MeetingDecisionResult(1L, content, 0, MeetingItemSource.MANUAL);
	}

	private static MeetingActionItemResult action(
		final String content,
		final String dueDate,
		final ActionItemStatus status,
		final Long taskId
	) {
		return new MeetingActionItemResult(1L, content, 3L, "박세훈", dueDate == null ? null : LocalDate.parse(dueDate),
			status, MeetingItemSource.MANUAL, taskId);
	}

	private static Instant kst(final String dateTime) {
		return LocalDateTime.parse(dateTime).atZone(KST).toInstant();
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
