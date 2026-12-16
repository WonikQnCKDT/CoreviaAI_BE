package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayValues;

/** 지연 판정 순서를 적용한다. 앞 조건에 걸리면 뒤 조건은 보지 않는다. */
public final class DelayJudge {

    private DelayJudge() {
    }

    public static DelayJudgment judge(final DelayValues values, final boolean completed, final int progressPercent) {
        if (completed || progressPercent >= 100) {
            return DelayJudgment.COMPLETED;
        }
        if (values.d11() > 0) {
            return DelayJudgment.DELAY_OCCURRED;
        }
        if (values.zeroCapacity() || values.d09().signum() > 0) {
            return DelayJudgment.DELAY_RISK;
        }
        if (values.d05().signum() < 0) {
            return DelayJudgment.PROGRESS_BEHIND;
        }
        return DelayJudgment.NORMAL;
    }
}
