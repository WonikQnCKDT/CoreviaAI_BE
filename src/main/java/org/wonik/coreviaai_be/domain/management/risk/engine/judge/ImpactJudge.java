package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.ImpactIndicators.ImpactValues;

/**
 * 파급효과 판정 (PDF 01 3쪽, 명세 "영향 범위 판정"·"지연 원인 구분").
 * 영향 범위는 프로젝트 종료일 > 마일스톤 > 후행 업무 순으로 처음 충족한 값을 쓴다.
 */
public final class ImpactJudge {

    private ImpactJudge() {
    }

    /** 영향 범위: I12 &gt; 0 프로젝트 종료일, I07 &gt; 0 마일스톤, I06 &gt; 0 후행 업무, 그 외 없음. */
    public static ImpactStatus judge(final ImpactValues values) {
        if (values.i12() > 0) {
            return ImpactStatus.PROJECT_END;
        }
        if (values.i07() > 0) {
            return ImpactStatus.MILESTONE;
        }
        if (values.i06() > 0) {
            return ImpactStatus.SUCCESSOR;
        }
        return ImpactStatus.NONE;
    }

    /** 지연 원인: I14 &gt; 0 자체 추가 지연, I03 &gt; 0 선행 업무 영향 추정, 그 외 완료일 지연 없음. */
    public static ImpactCause cause(final ImpactValues values) {
        if (values.i14() > 0) {
            return ImpactCause.SELF_DELAY;
        }
        if (values.i03() > 0) {
            return ImpactCause.PREDECESSOR_DELAY;
        }
        return ImpactCause.NO_DELAY;
    }
}
