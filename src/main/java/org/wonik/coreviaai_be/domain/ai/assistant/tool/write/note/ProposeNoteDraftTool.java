package org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSourceType;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.ToolCallCollector;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;

import tools.jackson.databind.json.JsonMapper;

/**
 * 노트 저장을 제안만 한다. 노트를 만들지 않는다. 승인 후 저장은 챗봇의 승인 처리가 한다.
 * 폴더 ID가 있으면 승인 때 기존 노트 서비스가 질문자 소유인지 다시 확인한다.
 * <p>
 * 저장 위치는 항상 개인 노트다(폴더가 없으면 수신함). 프로젝트 노트는 아직 지원하지 않는다.
 * 이번 답변에서 도구가 모은 출처는 노트 본문 맨 아래에 "출처" 줄로 붙인다. 별도 저장 칸은 만들지 않는다.
 */
@Component
public class ProposeNoteDraftTool {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** 본문 아래에 붙이는 출처 최대 개수 */
	private static final int MAX_SOURCES = 10;
	/** 출처 한 줄에 쓰는 제목 최대 글자 수 */
	private static final int MAX_SOURCE_TITLE_LENGTH = 100;

	@Tool(name = AgentToolNames.PROPOSE_NOTE_DRAFT, description = "질문자의 개인 노트 저장을 제안합니다. 승인 전에는 저장하지 않습니다. "
		+ "항상 개인 노트에 저장하며 프로젝트 노트·지식 허브는 지원하지 않습니다. "
		+ "사용자가 저장 위치를 말하지 않아도 되고, 결과의 location을 사용자에게 알려 주세요. "
		+ "이번 답변에서 확인한 자료는 노트 본문 아래에 출처로 자동으로 붙습니다.")
	public String proposeNoteDraft(
		@ToolParam(description = "노트 제목") final String title,
		@ToolParam(description = "노트 본문") final String content,
		@ToolParam(description = "저장할 개인 폴더 ID. 없거나 0이면 수신함", required = false) @Nullable final Long folderId,
		final ToolContext toolContext
	) {
		if (AssistantToolContext.userId(toolContext) == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		// 모델은 비워도 되는 번호에 0을 보내는 일이 있다. 0은 폴더를 정하지 않은 것으로 본다.
		final Long folder = folderId != null && folderId == 0L ? null : folderId;
		final String safeTitle = required(title, AgentPendingAction.MAX_TITLE_LENGTH);
		final String safeContent = required(content, AgentPendingAction.MAX_CONTENT_LENGTH);
		if (safeTitle == null || safeContent == null || (folder != null && folder <= 0)) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		final ToolCallCollector collector = AssistantToolContext.collector(toolContext);
		final Body body = withSources(safeContent, collector.sources());
		final AgentPendingAction action;
		try {
			action = AgentPendingAction.saveNote(safeTitle, body.content(), folder, null);
		} catch (IllegalArgumentException exception) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		if (!collector.propose(action)) {
			return ToolResponses.error("PENDING_ACTION_EXISTS");
		}
		return JSON.writeValueAsString(Map.of(
			"status", "PROPOSED",
			"title", action.title(),
			"location", folder == null ? "개인 노트 · 수신함" : "개인 노트 · 선택한 폴더",
			"sourceCount", body.sourceCount()));
	}

	private static String required(final String value, final int max) {
		if (value == null) {
			return null;
		}
		final String stripped = value.strip();
		if (stripped.isEmpty() || stripped.length() > max) {
			return null;
		}
		return stripped;
	}

	/** 본문 뒤에 출처 줄을 붙인다. 출처가 없거나 붙이면 본문 최대 길이를 넘으면 본문을 그대로 둔다. */
	private static Body withSources(final String content, final List<AgentSource> sources) {
		final Set<String> seen = new HashSet<>();
		final StringBuilder footer = new StringBuilder("\n\n---\n출처\n");
		int count = 0;
		for (final AgentSource source : sources) {
			if (count >= MAX_SOURCES) {
				break;
			}
			if (!seen.add(source.type() + ":" + source.sourceId())) {
				continue;
			}
			footer.append("- [").append(label(source.type())).append("] ").append(cleanTitle(source.title()));
			if (source.versionNo() != null) {
				footer.append(" (v").append(source.versionNo()).append(')');
			}
			footer.append('\n');
			count++;
		}
		if (count == 0 || content.length() + footer.length() > AgentPendingAction.MAX_CONTENT_LENGTH) {
			return new Body(content, 0);
		}
		return new Body(content + footer.toString().stripTrailing(), count);
	}

	/** 줄바꿈을 공백으로 바꿔 출처 제목이 본문 구조를 바꾸지 못하게 하고, 너무 길면 자른다. */
	private static String cleanTitle(final String title) {
		final String oneLine = title.replaceAll("\\s+", " ").strip();
		if (oneLine.length() <= MAX_SOURCE_TITLE_LENGTH) {
			return oneLine;
		}
		int end = MAX_SOURCE_TITLE_LENGTH;
		if (Character.isHighSurrogate(oneLine.charAt(end - 1))) {
			end--;
		}
		return oneLine.substring(0, end) + "…";
	}

	private static String label(final AgentSourceType type) {
		return switch (type) {
			case KB, COMPANY_NOTE -> "지식 허브";
			case NOTE -> "노트";
			case FILE -> "파일";
			case PERSONAL_EVENT -> "개인 일정";
			case PROJECT_EVENT -> "프로젝트 일정";
			case TASK -> "업무";
			case PERSONAL_TODO -> "개인 할 일";
			case MILESTONE -> "마일스톤";
			case MEETING -> "회의록";
			case WORKLOG -> "업무일지";
		};
	}

	private record Body(String content, int sourceCount) {
	}
}
