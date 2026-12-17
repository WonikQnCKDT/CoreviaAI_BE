package org.wonik.aiserver.llm;

/** LLM을 쓰는 기능. 기능마다 사내·외부 모델을 서버 설정으로 고정한다(NFR-09, FR-ADM-05는 후속). */
public enum AiFeature {

    WBS_DRAFT,

    /** 업무일지 요약(FR-PSN-04). 개인 업무일지라 사내 모델로 고정 */
    WORKLOG_SUMMARY,

    /** 회의록 정리(FR-DOC-02) */
    MEETING_SUMMARY,

    /** 지식 허브 질문 응답(FR-KB-03). 사내 문서를 다루므로 사내 모델로 고정 */
    KB_ANSWER,

    /** 노트 요약(개인 노트 본문, 사내 모델 고정) */
    NOTE_SUMMARY,

    /** 주간 리포트 초안(FR-RPT-01). 업무일지 원문이 들어가므로 사내 모델로 고정 */
    WEEKLY_REPORT,

    /** 업무 구체화 초안(FR-TSK-11). 업무·회의록 본문이라 사내 모델로 고정 */
    TASK_ELABORATION,

    /** 챗봇 대화 컨텍스트 압축. 사내 모델 고정. */
    CHAT_CONTEXT_SUMMARY,

    /** 챗봇 Agent 답변(도구 선택 포함). 대화·노트 원문이라 사내 모델 고정. */
    CHAT_ASSISTANT,

    /** AI 리스크 분석 및 대응 방안 생성. 사내 모델 고정. */
    RISK_RESPONSE
}