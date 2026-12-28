package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.document;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.aiserver.llm.tool.ToolResultLimiter;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.meeting.service.MeetingService;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingActionItemResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDecisionResult;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;
import org.wonik.coreviaai_be.domain.feature.wbs.service.TaskDetailService;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskDetail;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubBrowseService;
import org.wonik.coreviaai_be.domain.knowledge.service.KnowledgeHubCompanyNoteService;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.time.BusinessCalendar;

/**
 * 챗봇의 문서 본문 읽기 도구(SCRUM-204, 05 설계 05번). 검색 도구는 짧은 발췌만 주므로, 요약이나 내용 질문에 필요한
 * 노트·지식 허브 문서·회의록·업무(WBS) 한 건의 본문을 가져온다. 요약은 모델이 한다.
 * <ul>
 * <li>노트: 화면이 노트를 여는 {@link NoteService#getNote}와 같은 규칙이다. 소유자와 공유받은 사람만 읽는다.
 * sourceId를 비우면 사용자가 지금 보고 있는 노트다.</li>
 * <li>지식 허브: {@link KnowledgeHubBrowseService#getPublished}가 열람 권한과 공개 상태를 확인하고 승인된 버전만 준다.</li>
 * <li>전사 공용 문서: 관리자가 직접 쓴 문서로 {@link KnowledgeHubCompanyNoteService#get}으로 읽는다. 로그인한 사용자 모두 읽을 수 있다.</li>
 * <li>회의록: 회의록 화면과 같은 {@link MeetingService#get}으로 읽는다.</li>
 * <li>업무: 업무 상세 화면과 같은 {@link TaskDetailService#find}로 읽는다. 설명과 완료 조건을 본문으로 준다.</li>
 * </ul>
 * 회의록과 업무는 프로젝트 데이터라서 그 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다.
 * 도구 결과는 가드(ToolResultLimiter)가 4000자에서 자른다. 그래서 본문을 최대 {@value #CHUNK_LENGTH}자씩 나눠 주고,
 * 결과 전체 길이가 {@value #RESULT_LIMIT}자를 넘으면 본문 조각을 줄인다. 남은 본문이 있으면 hasMore와 nextOffset으로 알려
 * 모델이 앞부분만 읽은 것을 밝히거나 이어서 읽게 한다. 회의록의 결정 사항·할 일과 업무의 완료 조건·기간은 첫 조각(offset 0)에만 담는다.
 * <p>
 * 작성자·참석자·담당자·등록자 이름과 업무 댓글은 모델에 보내지 않는다(NFR-09). 모델용 텍스트는 길이를 재거나 자르기 전에
 * {@link AssistantTextMasker}로 가린다. 화면의 출처 제목과 저장된 원문은 변경하지 않는다.
 * 문서가 없는 경우와 볼 권한이 없는 경우는 같은 NOT_FOUND로 알려 존재 여부를 드러내지 않는다.
 * 읽어도 "조회했음"({@code markSearched})은 표시하지 않고, 읽은 문서는 출처로 남긴다.
 */
@Component
public class ReadDocumentTool {

	static final int CHUNK_LENGTH = 3000;
	static final int MIN_CHUNK_LENGTH = 300;
	static final int TITLE_LENGTH = 100;
	static final int TEXT_LENGTH = 120;
	static final int CRITERIA_LENGTH = 500;
	static final int MAX_DECISIONS = 8;
	static final int MAX_ACTION_ITEMS = 6;
	/** 가드가 4000자에서 자르기 전에 끝나도록 둔 결과 전체 길이 상한. */
	static final int RESULT_LIMIT = ToolResultLimiter.DEFAULT_MAX_CHARS - 100;

	enum DocumentType {
		NOTE, KB, COMPANY_NOTE, MEETING, TASK
	}

	/** 읽어 온 문서 한 건. error가 있으면 실패다. firstPageOnly는 첫 조각에만 붙이는 항목이다. */
	private record Loaded(
		@Nullable String error,
		@Nullable AgentSource source,
		Map<String, Object> head,
		Map<String, Object> firstPageOnly,
		String content
	) {

		static Loaded failed(final String code) {
			return new Loaded(code, null, Map.of(), Map.of(), "");
		}
	}

	private final NoteService noteService;
	private final KnowledgeHubBrowseService knowledgeService;
	private final KnowledgeHubCompanyNoteService companyNoteService;
	private final MeetingService meetingService;
	private final TaskDetailService taskDetailService;
	private final ProjectDataGuard projectDataGuard;
	private final AssistantTextMasker masker;

	public ReadDocumentTool(
		final NoteService noteService,
		final KnowledgeHubBrowseService knowledgeService,
		final KnowledgeHubCompanyNoteService companyNoteService,
		final MeetingService meetingService,
		final TaskDetailService taskDetailService,
		final ProjectDataGuard projectDataGuard,
		final AssistantTextMasker masker
	) {
		this.noteService = noteService;
		this.knowledgeService = knowledgeService;
		this.companyNoteService = companyNoteService;
		this.meetingService = meetingService;
		this.taskDetailService = taskDetailService;
		this.projectDataGuard = projectDataGuard;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.READ_DOCUMENT, description = """
		노트, 지식 허브 문서, 회의록, 업무 한 건의 본문을 읽어 옵니다. 검색 결과는 일부만 보여 주므로, 요약하거나 내용을 자세히 답해야 할 때 이 도구로 본문을 읽으세요.
		sourceType은 NOTE(노트), KB(지식 허브 승인 문서), COMPANY_NOTE(지식 허브 전사 공용 문서), MEETING(회의록), TASK(업무 설명)이고, sourceId는 검색 결과의 id입니다.
		NOTE는 sourceId를 비우면 사용자가 지금 보고 있는 노트를 읽습니다("지금 보고 있는 노트 요약해 줘").
		MEETING과 TASK는 projectId가 필요합니다. 검색 결과에 projectId가 있으면 그 값을 쓰고, 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.
		어떤 문서인지 알 수 없으면 추측하지 말고 먼저 검색하거나 사용자에게 물어보세요.
		본문은 한 번에 일부(약 3,000자 이하)만 돌려줍니다. 결과의 hasMore가 true면 앞부분만 읽은 것입니다. 이때 요약이나 답에 '앞부분만 읽었다'고 밝히거나, 더 읽어야 하면 nextOffset 값을 offset에 넣어 다시 부르세요.
		KB 문서는 승인된 버전만 읽습니다. 회의록과 업무의 작성자·참석자·담당자·댓글은 알려 주지 않습니다. 회의록의 결정 사항·할 일, 업무의 완료 조건·기간은 첫 조각에만 들어 있습니다.
		NOT_FOUND는 문서가 없거나 볼 수 없다는 뜻이니, 있다고 가정하지 말고 사용자에게 그대로 알려 주세요.""")
	public String readDocument(
		@ToolParam(description = "문서 종류: NOTE, KB, COMPANY_NOTE, MEETING, TASK") final String sourceType,
		@ToolParam(description = "문서 ID(검색 결과의 id). NOTE는 비우면 지금 보고 있는 노트", required = false) @Nullable final Long sourceId,
		@ToolParam(description = "MEETING, TASK일 때 프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		@ToolParam(description = "이어 읽을 시작 위치. 처음은 0이고, 이어 읽을 때는 앞 결과의 nextOffset", required = false) @Nullable final Integer offset,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final DocumentType type = parseType(sourceType);
		if (type == null) {
			return ToolResponses.error("INVALID_SOURCE_TYPE");
		}
		final int start = offset == null ? 0 : offset;
		if (start < 0) {
			return ToolResponses.error("INVALID_OFFSET");
		}

		final Loaded loaded = switch (type) {
			case NOTE -> loadNote(userId, sourceId, toolContext);
			case KB -> loadKnowledge(userId, sourceId);
			case COMPANY_NOTE -> loadCompanyNote(sourceId);
			case MEETING -> loadMeeting(userId, sourceId, projectId, toolContext);
			case TASK -> loadTask(userId, sourceId, projectId, toolContext);
		};
		if (loaded.error() != null) {
			return ToolResponses.error(loaded.error());
		}

		// offset과 nextOffset은 모두 가린 결과를 기준으로 한다. 조각 경계에서 원문 일부가 새지 않게 한다.
		final String content = loaded.content();
		final int total = content.length();
		if (start > 0 && start >= total) {
			return ToolResponses.error("INVALID_OFFSET");
		}
		// 결과 전체가 가드의 길이 제한 안에 들어올 때까지 본문 조각을 줄인다. 줄바꿈 등은 JSON에서 길어지므로 실제 길이로 잰다.
		int length = Math.min(CHUNK_LENGTH, total - start);
		String result;
		while (true) {
			final int end = safeEnd(content, start + length);
			result = render(loaded, content.substring(start, end), start, end, total);
			if (result.length() <= RESULT_LIMIT || length <= MIN_CHUNK_LENGTH) {
				break;
			}
			length = Math.max(MIN_CHUNK_LENGTH, length * 9 / 10);
		}
		if (loaded.source() != null) {
			AssistantToolContext.collector(toolContext).addSource(loaded.source());
		}
		return result;
	}

	private Loaded loadNote(final Long userId, final @Nullable Long sourceId, final ToolContext toolContext) {
		final Long id = sourceId != null && sourceId > 0 ? sourceId : screenId(toolContext, ToolContextKeys.NOTE_ID);
		if (id == null || id <= 0) {
			return Loaded.failed("SOURCE_ID_REQUIRED");
		}
		final Note note;
		try {
			note = noteService.getNote(userId, id).note();
		} catch (CustomException exception) {
			return Loaded.failed(exception.getErrorCode() == ErrorCode.NOTE_NOT_FOUND ? "NOT_FOUND" : "DOCUMENT_UNAVAILABLE");
		}
		final Map<String, Object> head = new LinkedHashMap<>();
		head.put("kind", AgentSourceType.NOTE.name());
		head.put("id", note.getId());
		head.put("title", shorten(masker.mask(note.getTitle()), TITLE_LENGTH));
		return new Loaded(null,
			new AgentSource(AgentSourceType.NOTE, note.getId(), sourceTitle(note.getTitle(), "노트"), null, null),
			head, Map.of(), masker.mask(note.getContent()));
	}

	private Loaded loadKnowledge(final Long userId, final @Nullable Long sourceId) {
		if (sourceId == null || sourceId <= 0) {
			return Loaded.failed("SOURCE_ID_REQUIRED");
		}
		final KnowledgeHubEntryView entry;
		try {
			entry = knowledgeService.getPublished(userId, sourceId);
		} catch (CustomException exception) {
			return Loaded.failed(exception.getErrorCode() == ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND
				? "NOT_FOUND" : "DOCUMENT_UNAVAILABLE");
		}
		final Map<String, Object> head = new LinkedHashMap<>();
		head.put("kind", AgentSourceType.KB.name());
		head.put("id", entry.registrationId());
		head.put("title", shorten(masker.mask(entry.title()), TITLE_LENGTH));
		head.put("versionNo", entry.versionNo());
		return new Loaded(null,
			new AgentSource(AgentSourceType.KB, entry.registrationId(), sourceTitle(entry.title(), "지식 허브 문서"),
				entry.versionNo(), null),
			head, Map.of(), masker.mask(entry.content()));
	}

	private Loaded loadCompanyNote(final @Nullable Long sourceId) {
		if (sourceId == null || sourceId <= 0) {
			return Loaded.failed("SOURCE_ID_REQUIRED");
		}
		final Note note;
		try {
			note = companyNoteService.get(sourceId);
		} catch (CustomException exception) {
			return Loaded.failed(exception.getErrorCode() == ErrorCode.KNOWLEDGE_COMPANY_NOTE_NOT_FOUND
				? "NOT_FOUND" : "DOCUMENT_UNAVAILABLE");
		}
		final Map<String, Object> head = new LinkedHashMap<>();
		head.put("kind", AgentSourceType.COMPANY_NOTE.name());
		head.put("id", note.getId());
		head.put("title", shorten(masker.mask(note.getTitle()), TITLE_LENGTH));
		return new Loaded(null,
			new AgentSource(AgentSourceType.COMPANY_NOTE, note.getId(), sourceTitle(note.getTitle(), "전사 공용 문서"), null, null),
			head, Map.of(), masker.mask(note.getContent()));
	}

	private Loaded loadMeeting(
		final Long userId,
		final @Nullable Long sourceId,
		final @Nullable Long projectId,
		final ToolContext toolContext
	) {
		final String denied = projectDenied(userId);
		if (denied != null) {
			return Loaded.failed(denied);
		}
		if (sourceId == null || sourceId <= 0) {
			return Loaded.failed("SOURCE_ID_REQUIRED");
		}
		final Long target = targetProject(projectId, toolContext);
		if (target == null) {
			return Loaded.failed("PROJECT_REQUIRED");
		}
		final MeetingDetailResult detail;
		try {
			detail = meetingService.get(userId, target, sourceId);
		} catch (CustomException exception) {
			return Loaded.failed(projectError(exception.getErrorCode(), ErrorCode.MEETING_NOT_FOUND, "MEETINGS_DISABLED",
				"MEETINGS_UNAVAILABLE"));
		}
		final AssistantTextMasker documentMasker = masker.forMeeting(detail);
		final Map<String, Object> head = new LinkedHashMap<>();
		head.put("kind", AgentSourceType.MEETING.name());
		head.put("id", detail.id());
		head.put("title", shorten(documentMasker.mask(detail.title()), TITLE_LENGTH));
		head.put("heldAt", LocalDateTime.ofInstant(detail.heldAt(), BusinessCalendar.ZONE)
			.truncatedTo(ChronoUnit.MINUTES).toString());
		return new Loaded(null,
			new AgentSource(AgentSourceType.MEETING, detail.id(), sourceTitle(detail.title(), "회의록"), null,
				LocalDate.ofInstant(detail.heldAt(), BusinessCalendar.ZONE)),
			head, meetingExtras(detail, documentMasker), documentMasker.mask(detail.content()));
	}

	private Loaded loadTask(
		final Long userId,
		final @Nullable Long sourceId,
		final @Nullable Long projectId,
		final ToolContext toolContext
	) {
		final String denied = projectDenied(userId);
		if (denied != null) {
			return Loaded.failed(denied);
		}
		if (sourceId == null || sourceId <= 0) {
			return Loaded.failed("SOURCE_ID_REQUIRED");
		}
		final Long target = targetProject(projectId, toolContext);
		if (target == null) {
			return Loaded.failed("PROJECT_REQUIRED");
		}
		final TaskDetail detail;
		try {
			detail = taskDetailService.find(userId, target, sourceId);
		} catch (CustomException exception) {
			return Loaded.failed(projectError(exception.getErrorCode(), ErrorCode.WBS_TASK_NOT_FOUND, "TASKS_DISABLED",
				"TASKS_UNAVAILABLE"));
		}
		final WbsTask task = detail.task();
		final AssistantTextMasker documentMasker = masker.forTask(detail);
		final Map<String, Object> head = new LinkedHashMap<>();
		head.put("kind", AgentSourceType.TASK.name());
		head.put("id", task.getId());
		head.put("title", shorten(documentMasker.mask(task.getName()), TITLE_LENGTH));
		head.put("status", task.getStatus() == null ? null : task.getStatus().name());
		head.put("progress", task.getProgress());

		// 담당자·등록자 이름과 댓글은 보내지 않는다(NFR-09).
		final Map<String, Object> extras = new LinkedHashMap<>();
		extras.put("start", task.getStartDate() == null ? null : task.getStartDate().toString());
		extras.put("due", task.getEndDate() == null ? null : task.getEndDate().toString());
		extras.put("completionCriteria", shorten(documentMasker.mask(task.getCompletionCriteria()), CRITERIA_LENGTH));
		return new Loaded(null,
			new AgentSource(AgentSourceType.TASK, task.getId(), sourceTitle(task.getName(), "업무"), null, null),
			head, extras, documentMasker.mask(task.getDescription()));
	}

	/** 결정 사항과 할 일. 담당자 이름·ID는 보내지 않는다(NFR-09). */
	private static Map<String, Object> meetingExtras(
		final MeetingDetailResult detail,
		final AssistantTextMasker documentMasker
	) {
		final Map<String, Object> extras = new LinkedHashMap<>();
		final List<MeetingDecisionResult> decisions = detail.decisions() == null ? List.of() : detail.decisions();
		final List<String> decisionTexts = new ArrayList<>();
		for (final MeetingDecisionResult decision : decisions) {
			if (decisionTexts.size() == MAX_DECISIONS) {
				break;
			}
			decisionTexts.add(shorten(documentMasker.mask(decision.content()), TEXT_LENGTH));
		}
		extras.put("decisions", decisionTexts);
		extras.put("decisionsTruncated", decisions.size() > decisionTexts.size());

		final List<MeetingActionItemResult> actionItems = detail.actionItems() == null ? List.of() : detail.actionItems();
		final List<Map<String, Object>> actionTexts = new ArrayList<>();
		for (final MeetingActionItemResult item : actionItems) {
			if (actionTexts.size() == MAX_ACTION_ITEMS) {
				break;
			}
			final Map<String, Object> action = new LinkedHashMap<>();
			action.put("content", shorten(documentMasker.mask(item.content()), TEXT_LENGTH));
			action.put("dueDate", item.dueDate() == null ? null : item.dueDate().toString());
			action.put("status", item.status() == null ? null : item.status().name());
			action.put("linkedTaskId", item.taskId());
			actionTexts.add(action);
		}
		extras.put("actionItems", actionTexts);
		extras.put("actionItemsTruncated", actionItems.size() > actionTexts.size());
		return extras;
	}

	private static String render(
		final Loaded loaded,
		final String chunk,
		final int start,
		final int end,
		final int total
	) {
		final Map<String, Object> entry = new LinkedHashMap<>(loaded.head());
		if (start == 0) {
			entry.putAll(loaded.firstPageOnly());
		}
		entry.put("content", chunk);
		final boolean hasMore = end < total;
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("offset", start);
		meta.put("returnedLength", end - start);
		meta.put("totalLength", total);
		meta.put("hasMore", hasMore);
		meta.put("nextOffset", hasMore ? end : null);
		return ToolResponses.ok(List.of(entry), meta);
	}

	/** 글자 조각의 끝이 이모지 같은 두 칸짜리 글자의 한가운데면 한 칸 앞에서 끊는다. */
	private static int safeEnd(final String text, final int end) {
		if (end > 0 && end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
			return end - 1;
		}
		return end;
	}

	private static @Nullable DocumentType parseType(final @Nullable String value) {
		if (value == null) {
			return null;
		}
		try {
			return DocumentType.valueOf(value.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException exception) {
			return null;
		}
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "PROJECT_DATA_UNAVAILABLE";
		}
	}

	/** 모델이 '지정 안 함'을 0으로 보내는 경우가 있어 0 이하도 비운 것으로 보고, 비면 화면의 프로젝트를 쓴다. */
	private static @Nullable Long targetProject(final @Nullable Long projectId, final ToolContext toolContext) {
		final Long target = projectId != null && projectId > 0 ? projectId : screenId(toolContext, ToolContextKeys.PROJECT_ID);
		return target == null || target <= 0 ? null : target;
	}

	/** 챗봇을 연 화면의 ID. 권한의 근거가 아니며, 읽는 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenId(final ToolContext toolContext, final String key) {
		final Object value = toolContext.getContext().get(key);
		return value instanceof Long id ? id : null;
	}

	/** 조회 실패는 모델이 다음 행동을 고를 수 있는 코드로만 알린다. 서비스 원문 메시지는 보내지 않는다. */
	private static String projectError(
		final ErrorCode code,
		final ErrorCode notFound,
		final String disabled,
		final String unavailable
	) {
		if (code == ErrorCode.FEATURE_DISABLED) {
			return disabled;
		}
		if (code == ErrorCode.PROJECT_NOT_FOUND) {
			return "PROJECT_NOT_FOUND";
		}
		if (code == notFound) {
			return "NOT_FOUND";
		}
		return unavailable;
	}

	/** 출처 제목은 비어 있을 수 없다. 제목이 비어 있는 문서는 이름을 대신 붙인다. */
	private static String sourceTitle(final @Nullable String title, final String fallback) {
		return title == null || title.isBlank() ? fallback : shorten(title.strip(), TITLE_LENGTH);
	}

	private static String shorten(final @Nullable String text, final int length) {
		if (text == null) {
			return "";
		}
		return text.length() <= length ? text : text.substring(0, length);
	}
}
