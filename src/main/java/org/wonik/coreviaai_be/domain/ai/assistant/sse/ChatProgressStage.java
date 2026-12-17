package org.wonik.coreviaai_be.domain.ai.assistant.sse;

/** 챗봇 SSE 진행 상태 구분. */
public enum ChatProgressStage {

    PREPARING("대화 내역 확인 중"),
    COMPRESSING("이전 대화 정리 중"),
    ANALYZING("질문 분석 중"),
    SEARCHING("관련 자료 검색 중"),
    TOOL_EXECUTING("요청한 기능 실행 중"),
    GENERATING("답변 생성 중"),
    VERIFYING("답변 및 출처 확인 중");

    private final String message;

    ChatProgressStage(final String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}