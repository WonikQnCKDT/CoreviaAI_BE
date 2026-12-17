package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

/** 지연 판정 결과. 판정 순서는 PDF 01 "판단 규칙"과 같다. */
public enum DelayJudgment {
    /** 진척률 100% 이상 또는 완료 처리된 업무 */
    COMPLETED,
    /** 1. 마감이 지났는데 진척률이 100% 미만 */
    DELAY_OCCURRED,
    /** 2. 잔여 가용 공수가 부족 (D09 > 0 또는 가용 공수 0) */
    DELAY_RISK,
    /** 3. 기간 경과율보다 진척률이 낮음 (D05 < 0) */
    PROGRESS_BEHIND,
    /** 4. 위 조건에 해당하지 않음 */
    NORMAL
}
