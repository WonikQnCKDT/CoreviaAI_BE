package org.wonik.coreviaai_be.domain.ai.assistant.collector;

/**
 * 도구 실행에 서버가 넣는 컨텍스트 이름.
 * 모델이 보내는 인자 JSON의 사용자 ID는 쓰지 않는다. 질문자 ID는 인증 정보에서만 온다.
 */
public final class ToolContextKeys {

	public static final String USER_ID = "userId";
	public static final String SESSION_ID = "sessionId";
	public static final String NOTE_ID = "noteId";
	public static final String PROJECT_ID = "projectId";
	public static final String COLLECTOR = "collector";
	public static final String ACTOR = "actor";
	public static final String SEEN_CALLS = "seenCalls";
	public static final String PROGRESS = "progress";

	private ToolContextKeys() {
	}
}
