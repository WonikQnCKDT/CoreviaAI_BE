package org.wonik.coreviaai_be.domain.management.risk.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskTaskResult;

/** 저장 시점의 업무별 판정 근거. 이름/담당자/마감일은 현재 WBS와 taskId로 연결한다. */
public record RiskTaskDetailResponse(
	Long taskId, DelayJudgment delayJudgment, ImpactStatus impactStatus, ImpactCause impactCause,
	int d01, int d02, int d03, BigDecimal d04, BigDecimal d05, BigDecimal d06,
	BigDecimal d07, BigDecimal d08, BigDecimal d09, BigDecimal d10, int d11, boolean zeroCapacity,
	int i01, LocalDate i02, int i03, int i05, int i06, int i07, int i12, int i14
) {
	public static RiskTaskDetailResponse from(final RiskTaskResult row) {
		return new RiskTaskDetailResponse(row.getTaskId(), row.getDelayJudgment(), row.getImpactStatus(),
			row.getImpactCause(), row.getD01(), row.getD02(), row.getD03(), row.getD04(), row.getD05(),
			row.getD06(), row.getD07(), row.getD08(), row.getD09(), row.getD10(), row.getD11(),
			row.isZeroCapacity(), row.getI01(), row.getI02(), row.getI03(), row.getI05Inbound(),
			row.getI06(), row.getI07(), row.getI12(), row.getI14());
	}
}
