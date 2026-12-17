package org.wonik.coreviaai_be.domain.ai.aiagent.service.command;

/**
 * 사용자가 챗봇을 연 화면의 정보(SCRUM-204). "이 노트 요약해 줘"처럼 대상을 가리키는 질문을 풀 때 힌트로만 쓴다.
 * <p>
 * 권한의 근거가 아니다. Agent는 여기 있는 ID라도 질문자에게 볼 권한이 있는지 원본 정책으로 다시 확인한다.
 * 해당 화면이 아니면 값을 비워 둔다(null).
 *
 * @param noteId    보고 있는 노트 ID. 없으면 null
 * @param projectId 들어가 있는 프로젝트 ID. 없으면 null
 */
public record AgentPageContext(Long noteId, Long projectId) {

	/** 특정 화면 정보가 없을 때 */
	public static final AgentPageContext EMPTY = new AgentPageContext(null, null);

	public AgentPageContext {
		requirePositiveOrNull(noteId, "noteId");
		requirePositiveOrNull(projectId, "projectId");
	}

	private static void requirePositiveOrNull(final Long id, final String name) {
		if (id != null && id <= 0) {
			throw new IllegalArgumentException(name + "는 0보다 커야 한다");
		}
	}
}
