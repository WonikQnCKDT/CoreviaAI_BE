package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

/** 파급효과 상태. 위에서부터 우선순위가 높다. */
public enum ImpactStatus {
    /** 프로젝트 종료일을 늦추는 경로에 있는 업무 */
    PROJECT_END,
    /** 마일스톤 목표일을 넘기는 업무 */
    MILESTONE,
    /** 후행 업무의 완료가 늦어지는 업무 */
    SUCCESSOR,
    /** 일정 영향 없음 */
    NONE
}
