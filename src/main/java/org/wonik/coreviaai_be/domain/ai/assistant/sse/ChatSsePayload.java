package org.wonik.coreviaai_be.domain.ai.assistant.sse;

/** 챗봇 SSE 이벤트별 데이터 구조. */
public final class ChatSsePayload {

    private ChatSsePayload() {
    }

    /** 요청 처리 시작 정보. */
    public record Start(
            String requestId,
            Long sessionId,
            Long userMessageId
    ) {
    }

    /** 현재 요청의 처리 진행 상태. */
    public record Progress(
            ChatProgressStage stage,
            String message
    ) {
    }

    /** 실시간으로 생성된 AI 답변 조각. */
    public record Delta(
            String text
    ) {
    }

	/** 최종 답. 글자 조각과 다르면 이 답을 저장·표시의 기준으로 삼는다. navigation이 있으면 화면이 그곳으로 이동한다. */
	public record Result(
		String outcome,
		String answer,
		boolean aiGenerated,
		String intent,
		java.util.List<Source> sources,
		PendingActionRef pendingAction,
		Navigation navigation
	) {

		/** 이동 안내 없이 만든다. 기존 생성 방식을 그대로 쓸 수 있게 둔다 */
		public Result(
			final String outcome,
			final String answer,
			final boolean aiGenerated,
			final String intent,
			final java.util.List<Source> sources,
			final PendingActionRef pendingAction
		) {
			this(outcome, answer, aiGenerated, intent, sources, pendingAction, null);
		}
	}

	/** 출처. 본문과 경로는 담지 않는다. */
	public record Source(String type, Long sourceId, String title) {
	}

	/** 화면 이동 안내. 있으면 화면이 해당 화면으로 이동한다. 예: target=RISK_REPORT, projectId=12. 없으면 Result에서 null이다. */
	public record Navigation(String target, Long projectId) {
	}

	/** 승인 대기. 본문은 담지 않고 확인 API에 넘길 id와 제목만 담는다. */
	public record PendingActionRef(String actionId, String type, String title) {
	}

	/** 정상 처리 종료 정보. */
	public record Done(
            String requestId,
            Long sessionId
    ) {
    }

    /** 요청 처리 실패 정보. */
    public record Error(
            String code,
            String message
    ) {
    }
}