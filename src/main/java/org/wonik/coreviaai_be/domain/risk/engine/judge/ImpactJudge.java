package org.wonik.coreviaai_be.domain.risk.engine.judge;

import org.wonik.coreviaai_be.domain.risk.engine.calc.ImpactIndicators.ImpactValues;

/** 파급효과 상태 분류. 프로젝트 종료 영향 > 마일스톤 영향 > 후행 업무 영향 순으로 본다. */
public final class ImpactJudge {

    private ImpactJudge() {
    }

    public static ImpactStatus judge(final ImpactValues values, final boolean projectDelayed) {
        if (projectDelayed && values.reachesProjectEnd()) {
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
}
