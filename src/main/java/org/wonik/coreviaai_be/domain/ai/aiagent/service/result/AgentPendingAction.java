package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

/**
 * 사용자 확인이 필요한 작업 제안(SCRUM-204). Agent는 제안만 돌려주고 실제 저장은 하지 않는다.
 * <p>
 * 챗봇(SCRUM-203)이 승인 대기로 보관하고(Redis TTL·1회용), 사용자가 확인하면 기존 노트 서비스로 저장한다.
 * 저장할 때 소유자·폴더·프로젝트 권한은 챗봇 쪽에서 기존 서비스가 다시 확인한다. SSE가 끊겨도 자동 저장하지 않는다.
 * 제목·본문 길이는 기존 노트 생성 규칙(CreateNoteRequest)과 같게 맞춰, 승인 후 저장 단계에서 실패하지 않게 한다.
 *
 * @param type      제안 종류
 * @param title     노트 제목. 앞뒤 공백을 없애고 {@link #MAX_TITLE_LENGTH}자 이하
 * @param content   노트 본문(Markdown). {@link #MAX_CONTENT_LENGTH}자 이하
 * @param folderId  저장할 폴더. 개인 노트에서 null이면 수신함. 프로젝트 노트는 필수
 * @param projectId 프로젝트 노트로 저장할 때의 프로젝트. 개인 노트면 null
 */
public record AgentPendingAction(
	Type type,
	String title,
	String content,
	Long folderId,
	Long projectId
) {

	/** 노트 제목 최대 글자 수(CreateNoteRequest와 같다) */
	public static final int MAX_TITLE_LENGTH = 200;
	/** 노트 본문 최대 글자 수(CreateNoteRequest와 같다) */
	public static final int MAX_CONTENT_LENGTH = 50_000;

	/** 제안 종류 */
	public enum Type {
		/** 노트 저장 */
		SAVE_NOTE
	}

	public AgentPendingAction {
		if (type == null) {
			throw new IllegalArgumentException("type은 비어 있을 수 없다");
		}
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("title은 비어 있을 수 없다");
		}
		title = title.strip();
		if (title.length() > MAX_TITLE_LENGTH) {
			throw new IllegalArgumentException("title은 " + MAX_TITLE_LENGTH + "자를 넘을 수 없다");
		}
		if (content == null || content.isBlank()) {
			throw new IllegalArgumentException("content는 비어 있을 수 없다");
		}
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new IllegalArgumentException("content는 " + MAX_CONTENT_LENGTH + "자를 넘을 수 없다");
		}
		if (folderId != null && folderId <= 0) {
			throw new IllegalArgumentException("folderId는 0보다 커야 한다");
		}
		if (projectId != null && projectId <= 0) {
			throw new IllegalArgumentException("projectId는 0보다 커야 한다");
		}
		if (projectId != null && folderId == null) {
			throw new IllegalArgumentException("프로젝트 노트는 folderId가 필요하다");
		}
	}

	/** 노트 저장 제안을 만든다 */
	public static AgentPendingAction saveNote(final String title, final String content, final Long folderId,
		final Long projectId) {
		return new AgentPendingAction(Type.SAVE_NOTE, title, content, folderId, projectId);
	}
}

