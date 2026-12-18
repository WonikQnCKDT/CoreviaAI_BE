package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

/** 업무 완료일 지연의 원인 구분 (명세 "지연 원인 구분"). */
public enum ImpactCause {
    /** 선행 업무에서 전달된 지연을 뺀 뒤에도 지연이 남는다 (자체 추가 지연 추정). */
    SELF_DELAY,
    /** 지연은 있지만 자체 추가 지연이 없다 (선행 업무 영향 추정). */
    PREDECESSOR_DELAY,
    /** 예상 완료일이 계획보다 늦지 않다. */
    NO_DELAY
}
