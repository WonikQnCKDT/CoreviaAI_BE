package org.wonik.coreviaai_be.domain.management.risk.engine.judge;

import java.math.BigDecimal;

/** 과부하 판정. W03 > 0 이면 편중 위험이다. 개인 단위 결과이므로 표시 범위는 별도로 제한해야 한다. */
public final class OverloadJudge {

    private OverloadJudge() {
    }

    public enum Judgment {
        /** W03 > 0 */
        OVERLOAD_RISK,
        /** W03 <= 0 */
        NORMAL
    }

    public static Judgment judge(final BigDecimal w03) {
        return w03.signum() > 0 ? Judgment.OVERLOAD_RISK : Judgment.NORMAL;
    }
}
