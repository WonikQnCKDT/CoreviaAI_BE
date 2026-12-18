package org.wonik.coreviaai_be.domain.ai.assistant.tool.read.project;

import java.time.LocalDate;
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
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.policy.AssistantTextMasker;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.read.ProjectDataGuard;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.ProjectQueryService;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

/**
 * 챗봇의 프로젝트 찾기 도구(SCRUM-204, 05 설계 01번 find_project). 사용자가 말한 프로젝트 이름을 프로젝트 ID로 바꾼다.
 * <p>
 * 프로젝트 목록 화면(FR-PRJ-01)과 같은 {@link ProjectQueryService#findPage}로 읽으므로, 공개 범위(요구사항 명세서 3.1·3.2) 밖의 프로젝트는
 * 처음부터 결과에 없다. 목록 API에는 이름 조건이 없어 한 번에 100개씩 최대 {@link #MAX_PAGES}번 읽고 이름·코드로 거른다.
 * 다 읽지 못했으면 complete=false로 알려 "없다"고 단정하지 않게 한다. 보관된 프로젝트는 목록 화면 기본값처럼 넣지 않는다.
 * 서비스를 부르기 전에 {@link ProjectDataGuard}로 시스템 관리자를 막는다(화면 API /api/projects/**와 같은 기준).
 * 모델에는 ID·코드·이름·상태·기간·내 역할만 보내고 PM·부서 이름은 보내지 않는다(NFR-09).
 * <p>
 * 이 도구는 출처(AgentSource)를 남기지 않으므로 "조회했음"(markSearched)도 표시하지 않는다. 표시하면 출처가 없다는 이유로 최종 답이
 * "관련 문서 없음"으로 바뀌어, 프로젝트를 찾고도 사용자에게 보이지 않는다. 프로젝트 ID는 다른 도구를 부르기 위한 중간 값이고, 그 도구들이 출처를 남긴다.
 */
@Component
public class SearchProjectsTool {

	static final int LIMIT = 15;
	/** 목록 서비스를 읽는 최대 횟수. 한 번에 {@link CursorPageRequest#MAX_SIZE}개씩 읽는다. */
	static final int MAX_PAGES = 3;
	static final int PAGE_SIZE = CursorPageRequest.MAX_SIZE;
	private static final String PROJECT_SUFFIX = "프로젝트";

	private final ProjectQueryService projectQueryService;
	private final ProjectDataGuard projectDataGuard;
	private final AssistantTextMasker masker;

	public SearchProjectsTool(
		final ProjectQueryService projectQueryService,
		final ProjectDataGuard projectDataGuard,
		final AssistantTextMasker masker
	) {
		this.projectQueryService = projectQueryService;
		this.projectDataGuard = projectDataGuard;
		this.masker = masker;
	}

	@Tool(name = AgentToolNames.SEARCH_PROJECTS, description = """
		내가 볼 수 있는 프로젝트를 이름이나 코드로 찾아 프로젝트 ID를 알려 줍니다.
		사용자가 프로젝트를 이름으로 말하면(예: "포털 고도화 프로젝트 업무 알려줘") 먼저 이 도구로 ID를 찾은 뒤, 그 ID로 다른 도구를 부르세요.
		query는 프로젝트 이름이나 코드의 일부입니다(예: "포털 고도화"). 띄어쓰기와 대소문자는 구분하지 않습니다. 비우면 내가 볼 수 있는 프로젝트 목록을 줍니다.
		exactMatches가 1이면 exactMatch=true인 그 프로젝트를 쓰세요. 그렇지 않고 matched가 2 이상이면 어느 프로젝트인지 사용자에게 다시 물어보세요.
		결과가 없고 complete가 true면 "볼 수 있는 프로젝트 중에 없다"고 답하세요. complete가 false면 일부만 확인했으니 없다고 단정하지 마세요.""")
	public String searchProjects(
		@ToolParam(description = "프로젝트 이름이나 코드의 일부. 비우면 내 프로젝트 목록", required = false) @Nullable final String query,
		final ToolContext toolContext
	) {
		final Long userId = AssistantToolContext.userId(toolContext);
		if (userId == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final boolean listAll = query == null || query.isBlank();
		final String keyword = listAll ? "" : ToolResponses.text(query);
		if (keyword == null) {
			return ToolResponses.error("INVALID_QUERY");
		}
		final String denied = projectDenied(userId);
		if (denied != null) {
			return ToolResponses.error(denied);
		}

		final String fullKeyword = normalize(keyword);
		final String shortKeyword = keywordOf(keyword);
		final List<ProjectSummaryResult> exact = new ArrayList<>();
		final List<ProjectSummaryResult> partial = new ArrayList<>();
		String cursor = null;
		boolean complete = false;
		try {
			for (int read = 0; read < MAX_PAGES; read++) {
				final CursorPage<ProjectSummaryResult> page = projectQueryService.findPage(
					userId, CursorPageRequest.of(cursor, PAGE_SIZE), null, null, null, false);
				for (final ProjectSummaryResult result : page.items()) {
					final Match match = match(result.project(), fullKeyword, shortKeyword);
					if (match == Match.EXACT) {
						exact.add(result);
					} else if (match == Match.PARTIAL) {
						partial.add(result);
					}
				}
				if (!page.hasNext()) {
					complete = true;
					break;
				}
				cursor = page.nextCursor();
			}
		} catch (CustomException exception) {
			return ToolResponses.error("PROJECTS_UNAVAILABLE");
		}

		// 이름·코드가 그대로 같은 프로젝트를 앞에 둔다. 같은 묶음 안에서는 목록 화면처럼 최근 생성순이다.
		final List<Map<String, Object>> items = new ArrayList<>();
		addEntries(exact, true, items);
		addEntries(partial, false, items);
		final int matched = exact.size() + partial.size();
		final Map<String, Object> meta = new LinkedHashMap<>();
		meta.put("query", listAll ? null : masker.mask(keyword));
		meta.put("matched", matched);
		meta.put("exactMatches", exact.size());
		meta.put("hasMore", matched > items.size() || !complete);
		meta.put("complete", complete);
		meta.put("archivedIncluded", false);
		return ToolResponses.ok(items, meta);
	}

	private void addEntries(
		final List<ProjectSummaryResult> results,
		final boolean exactMatch,
		final List<Map<String, Object>> items
	) {
		for (final ProjectSummaryResult result : results) {
			if (items.size() == LIMIT) {
				return;
			}
			final Project project = result.project();
			final Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("projectId", project.getId());
			entry.put("code", project.getCode() == null ? null : masker.mask(project.getCode()));
			entry.put("name", masker.mask(project.getName()));
			entry.put("status", project.getStatus() == null ? null : project.getStatus().name());
			entry.put("startDate", text(project.getStartDate()));
			entry.put("endDate", text(project.getEndDate()));
			entry.put("myRoles", result.myActors() == null
				? List.of() : result.myActors().stream().map(ProjectActor::name).toList());
			entry.put("exactMatch", exactMatch);
			items.add(entry);
		}
	}

	/**
	 * 검색어가 비면 모든 프로젝트가 부분 일치다. 이름이나 코드가 검색어(끝의 '프로젝트'를 떼기 전·후 어느 쪽이든)와 같으면 완전 일치,
	 * 뗀 검색어를 포함하면 부분 일치다. 이름이 정말 '…프로젝트'로 끝나도 그대로 입력하면 완전 일치로 찾는다.
	 */
	private static Match match(final Project project, final String fullKeyword, final String shortKeyword) {
		if (shortKeyword.isEmpty()) {
			return Match.PARTIAL;
		}
		final String name = normalize(project.getName());
		final String code = normalize(project.getCode());
		if (name.equals(fullKeyword) || code.equals(fullKeyword) || name.equals(shortKeyword) || code.equals(shortKeyword)) {
			return Match.EXACT;
		}
		if (name.contains(shortKeyword) || code.contains(shortKeyword)) {
			return Match.PARTIAL;
		}
		return Match.NONE;
	}

	/**
	 * 검색어를 비교용으로 바꾼다. 사용자는 "포털 고도화 프로젝트"처럼 끝에 '프로젝트'를 붙여 말하지만 실제 이름에는 없는 경우가 많아,
	 * 끝의 '프로젝트'는 뗀다. 떼고 나서 비면 그대로 둔다('프로젝트'라는 이름 자체를 찾는 경우).
	 */
	static String keywordOf(final String keyword) {
		final String normalized = normalize(keyword);
		if (normalized.endsWith(PROJECT_SUFFIX) && normalized.length() > PROJECT_SUFFIX.length()) {
			return normalized.substring(0, normalized.length() - PROJECT_SUFFIX.length());
		}
		return normalized;
	}

	/** 띄어쓰기를 모두 지우고 소문자로 바꾼다. "업무 포털"과 "업무포털", "portal"과 "PORTAL"을 같게 본다. */
	static String normalize(final @Nullable String value) {
		if (value == null) {
			return "";
		}
		return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
	}

	/** 프로젝트 데이터를 볼 수 없는 사용자(시스템 관리자)면 오류 코드를, 볼 수 있으면 null을 돌려준다. */
	private @Nullable String projectDenied(final Long userId) {
		try {
			return projectDataGuard.canReadProjects(userId) ? null : "PROJECT_DATA_NOT_ALLOWED";
		} catch (CustomException exception) {
			return "PROJECTS_UNAVAILABLE";
		}
	}

	private static @Nullable String text(final @Nullable LocalDate date) {
		return date == null ? null : date.toString();
	}

	private enum Match {
		EXACT, PARTIAL, NONE
	}
}
