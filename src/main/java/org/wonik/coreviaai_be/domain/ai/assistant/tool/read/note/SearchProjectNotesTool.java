package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.note;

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
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolContextKeys;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 챗봇의 프로젝트 노트 검색 도구(SCRUM-204). 프로젝트 노트 탭에 공유된 노트에서 찾는다.
 * 개인 노트는 {@link SearchNotesTool}이 맡고, 이 도구는 프로젝트 노트만 읽는다.
 * <p>
 * 프로젝트 노트 화면 API(ProjectNoteController)와 같은 순서로 확인한다: 프로젝트가 보이는지, 노트 기능이 켜져 있는지.
 * 그 뒤 화면과 같은 {@link NoteService#listProjectNotes}로 목록을 읽고, 노트마다 읽기 권한({@link NoteAccessPolicy#canRead})을 다시 확인한다.
 * 시스템 관리자는 {@link ProjectDataGuard}로 먼저 막는다. 읽기만 하며 노트를 바꾸지 않는다.
 * <p>
 * 찾는 말은 띄어쓰기로 나눈 단어가 제목·본문에 모두 들어 있는 노트를 고른다(대소문자 무시). 찾는 말을 비우면 최근 노트를 보여 준다.
 * 모델에는 제목과 본문 발췌만 보내며 {@link AssistantTextMasker}로 민감정보를 가린다(SCRUM-114).
 * 사용자 화면의 출처 제목은 다른 조회 도구와 같이 가리지 않는다. 읽은 노트는 출처(NOTE)로 남기고(NFR-10),
 * 조회했음(markSearched)을 표시해 결과가 없으면 "관련 문서 없음"으로 답하게 한다.
 */
@Component
public class SearchProjectNotesTool {

	static final int LIMIT = 5;
	static final int MAX_WORDS = 5;

	private final NoteService noteService;
	private final NoteAccessPolicy noteAccessPolicy;
	private final ProjectAccessPolicy projectAccessPolicy;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectDataGuard projectDataGuard;
	private final AssistantTextMasker masker;

	public SearchProjectNotesTool(
		final NoteService noteService,
		final NoteAccessPolicy noteAccessPolicy,
		final ProjectAccessPolicy projectAccessPolicy,
		final ProjectFeatureAssignmentRepository featureRepository,
		final ProjectDataGuard projectDataGuard,
		final AssistantTextMasker masker
	) {
		this.noteService = noteService;
		this.noteAccessPolicy = noteAccessPolicy;
		this.projectAccessPolicy = projectAccessPolicy;
		this.featureRepository = featureRepository;
		this.projectDataGuard = projectDataGuard;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_PROJECT_NOTES, description = """
		한 프로젝트의 프로젝트 노트(프로젝트 노트 탭에 공유된 노트)에서 검색합니다. "이 프로젝트 노트에 API 내용 있어?", "프로젝트 노트에서 회의 정리 찾아줘" 같은 질문에 씁니다. 프로젝트 구성원이면 쓸 수 있습니다.
		내 개인 노트는 search_notes로, 회사 지식 문서는 search_knowledge로 찾으세요. 이 도구는 프로젝트 노트만 찾습니다.
		query는 찾을 말이며, 띄어쓰기로 나눈 단어가 제목이나 본문에 모두 들어 있는 노트를 줍니다. 비우면 최근 노트를 줍니다. 한 번에 최대 5건이고 hasMore가 true이면 더 있다는 뜻입니다.
		query에는 노트 제목에 있을 핵심 단어만 2~3개 넣으세요. 단어가 하나라도 없으면 그 노트는 나오지 않고, 앞의 5단어까지만 쓰입니다. 조사(을·를·과·와·은·는)가 붙은 말, '노트'·'찾아줘' 같은 말, 사용자가 한 문장에 적은 다른 노트의 단어는 넣지 마세요. 노트를 여러 개 찾을 때는 노트마다 따로 호출하세요.
		각 결과는 id, title, 본문 발췌(excerpt)입니다. 발췌는 본문 앞부분이니 필요한 내용이 없으면 read_document로 노트를 읽으세요.
		결과가 없으면 단어를 줄여 한 번 더 찾아 보고, 그래도 없으면 없다고 알려 주세요. NOTES_DISABLED 오류는 이 프로젝트에서 노트 기능을 쓰지 않는다는 뜻입니다.
		projectId를 비우거나 0으로 보내면 현재 화면의 프로젝트를 씁니다. 프로젝트를 이름으로 말하면 먼저 search_projects로 ID를 찾으세요.""")
	public String searchProjectNotes(
		@ToolParam(description = "프로젝트 ID. 비우거나 0이면 현재 화면의 프로젝트", required = false) @Nullable final Long projectId,
		@ToolParam(description = "찾을 말. 비우면 최근 노트", required = false) @Nullable final String query,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final boolean hasQuery = query != null && !query.isBlank();
		final String text = hasQuery ? ToolResponses.text(query) : null;
		if (hasQuery && text == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		final String denied = projectDenied(userId);
		if (denied != null) {
			return ToolResponses.error(denied);
		}
		// 모델이 '지정 안 함'을 0으로 보내는 경우가 있어 0 이하도 비운 것으로 본다.
		final Long target = projectId != null && projectId > 0 ? projectId : screenProjectId(toolContext);
		if (target == null || target <= 0) {
			return ToolResponses.error("PROJECT_REQUIRED");
		}

		final List<Note> notes;
		try {
			projectAccessPolicy.getVisibleProject(userId, target);
			if (!featureRepository.existsByProjectIdAndFeature(target, ProjectFeature.NOTE)) {
				return ToolResponses.error("NOTES_DISABLED");
			}
			notes = noteService.listProjectNotes(target);
		} catch (CustomException exception) {
			return ToolResponses.error(exception.getErrorCode() == ErrorCode.PROJECT_NOT_FOUND
				? "PROJECT_NOT_FOUND" : "NOTE_SEARCH_UNAVAILABLE");
		}

		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		collector.markSearched();
		final List<String> words = words(text);
		final List<Note> found = new ArrayList<>();
		for (final Note note : notes) {
			if (found.size() > LIMIT) {
				break;
			}
			if (matches(note, words) && noteAccessPolicy.canRead(note, userId)) {
				found.add(note);
			}
		}
		final boolean hasMore = found.size() > LIMIT;
		final List<Map<String, Object>> items = new ArrayList<>();
		for (final Note note : found) {
			if (items.size() == LIMIT) {
				break;
			}
			collector.addSource(new AgentSource(AgentSourceType.NOTE, note.getId(), sourceTitle(note.getTitle()), null, null));
			final Map<String, Object> item = new LinkedHashMap<>();
			item.put("id", note.getId());
			item.put("title", masker.mask(blankIfNull(note.getTitle())));
			item.put("excerpt", ToolResponses.excerpt(masker.mask(blankIfNull(note.getContent()))));
			items.add(item);
		}
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("projectId", target);
		meta.put("hasMore", hasMore);
		if (text != null) {
			meta.put("query", text);
		}
		return ToolResponses.ok(items, meta);
	}

	/** 찾는 말을 띄어쓰기로 나눈 단어. 소문자로 바꾸고 {@value #MAX_WORDS}개까지만 쓴다. 비었으면 모든 노트가 맞다. */
	private static List<String> words(final @Nullable String text) {
		final List<String> words = new ArrayList<>();
		if (text == null) {
			return words;
		}
		for (final String word : text.toLowerCase(Locale.ROOT).split("\\s+")) {
			if (!word.isEmpty() && words.size() < MAX_WORDS) {
				words.add(word);
			}
		}
		return words;
	}

	private static boolean matches(final Note note, final List<String> words) {
		if (words.isEmpty()) {
			return true;
		}
		final String all = (blankIfNull(note.getTitle()) + " " + blankIfNull(note.getContent())).toLowerCase(Locale.ROOT);
		return words.stream().allMatch(all::contains);
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "NOTE_SEARCH_UNAVAILABLE";
		}
	}

	/** 챗봇을 연 화면의 프로젝트 ID. 권한의 근거가 아니며, 서비스가 볼 수 있는지 다시 확인한다. */
	private static @Nullable Long screenProjectId(final ToolContext toolContext) {
		final Object value = toolContext.getContext().get(ToolContextKeys.PROJECT_ID);
		return value instanceof Long id ? id : null;
	}

	private static String blankIfNull(final @Nullable String text) {
		return text == null ? "" : text;
	}

	/** 출처 제목은 비어 있을 수 없다. 제목이 비어 있으면 종류 이름을 대신 붙인다. */
	private static String sourceTitle(final @Nullable String title) {
		return title == null || title.isBlank() ? "노트" : title.strip();
	}
}
