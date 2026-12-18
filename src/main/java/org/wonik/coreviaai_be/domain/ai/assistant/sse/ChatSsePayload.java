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

	/** 최종 답. 글자 조각과 다르면 이 답을 저장·표시의 기준으로 삼는다. */
	public record Result(
		String outcome,
		String answer,
		boolean aiGenerated,
		String intent,
		java.util.List<Source> sources,
		PendingActionRef pendingAction
	) {
	}

	/** 출처. 본문과 경로는 담지 않는다. */
	public record Source(String type, Long sourceId, String title) {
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