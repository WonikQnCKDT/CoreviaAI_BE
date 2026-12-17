package org.wonik.coreviaai_be.domain.management.risk.engine.result;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.DelayValues;
import org.wonik.coreviaai_be.domain.management.risk.engine.calc.ImpactIndicators.ImpactValues;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;

/** 업무 한 건의 지연·파급효과 결과. */
public record TaskRiskResult(
        long taskId,
        DelayValues delay,
        DelayJudgment delayJudgment,
        ImpactValues impact,
        ImpactStatus impactStatus,
        ImpactCause impactCause) {
}
