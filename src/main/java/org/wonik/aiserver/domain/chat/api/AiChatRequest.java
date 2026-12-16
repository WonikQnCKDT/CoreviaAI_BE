package org.wonik.aiserver.domain.chat.api;

import java.util.List;

import org.wonik.aiserver.llm.tool.LlmToolDefinition;

/**
 * 답변 생성에 넘기는 대화. 화면 ID는 힌트일 뿐이며 도구 구현이 권한을 다시 확인한다.
 */
public record AiChatRequest(
	String contextSummary,
	List<AiChatTurn> recentTurns,
	String question,
	Long noteId,
	Long projectId,
	List<LlmToolDefinition> tools
) {

	public AiChatRequest {
		if (question == null || question.isBlank()) {
			throw new IllegalArgumentException("question은 비어 있을 수 없다");
		}
		recentTurns = recentTurns == null ? List.of() : List.copyOf(recentTurns);
		tools = tools == null ? List.of() : List.copyOf(tools);
	}

	public record AiChatTurn(String role, String content) {

		public AiChatTurn {
			if (role == null || role.isBlank() || content == null || content.isBlank()) {
				throw new IllegalArgumentException("대화 한 턴은 role과 content가 필요하다");
			}
		}
	}
}
