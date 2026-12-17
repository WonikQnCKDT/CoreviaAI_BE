package org.wonik.coreviaai_be.domain.ai.assistant.tool.write.note;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.tool.AgentToolNames;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.assistant.collector.AssistantToolContext;
import org.wonik.coreviaai_be.domain.ai.assistant.tool.ToolResponses;

import tools.jackson.databind.json.JsonMapper;

/**
 * 노트 저장을 제안만 한다. 노트를 만들지 않는다. 승인 후 저장은 챗봇의 승인 처리가 한다.
 * 폴더 ID가 있으면 승인 때 기존 노트 서비스가 질문자 소유인지 다시 확인한다.
 */
@Component
public class ProposeNoteDraftTool {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Tool(name = AgentToolNames.PROPOSE_NOTE_DRAFT, description = "질문자의 개인 노트 저장을 제안합니다. 승인 전에는 저장하지 않습니다.")
	public String proposeNoteDraft(
		@ToolParam(description = "노트 제목") final String title,
		@ToolParam(description = "노트 본문") final String content,
		@ToolParam(description = "저장할 개인 폴더 ID. 없으면 수신함", required = false) @Nullable final Long folderId,
		final ToolContext toolContext
	) {
		if (AssistantToolContext.userId(toolContext) == null) {
			return ToolResponses.error("UNAUTHORIZED");
		}
		final String safeTitle = required(title, AgentPendingAction.MAX_TITLE_LENGTH);
		final String safeContent = required(content, AgentPendingAction.MAX_CONTENT_LENGTH);
		if (safeTitle == null || safeContent == null || (folderId != null && folderId <= 0)) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		final AgentPendingAction action;
		try {
			action = AgentPendingAction.saveNote(safeTitle, safeContent, folderId, null);
		} catch (IllegalArgumentException exception) {
			return ToolResponses.error("INVALID_NOTE_DRAFT");
		}
		if (!AssistantToolContext.collector(toolContext).propose(action)) {
			return ToolResponses.error("PENDING_ACTION_EXISTS");
		}
		return JSON.writeValueAsString(Map.of("status", "PROPOSED", "title", action.title()));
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
}
